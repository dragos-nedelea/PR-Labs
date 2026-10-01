#!/usr/bin/env python3
import csv
import os

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
BASE_DIR = os.path.dirname(SCRIPT_DIR)
CSV_FILE = os.path.join(BASE_DIR, "benchmark_results.csv")
CHARTS_DIR = os.path.join(BASE_DIR, "charts")

os.makedirs(CHARTS_DIR, exist_ok=True)

def read_data():
    if not os.path.exists(CSV_FILE):
        print(f"Error: {CSV_FILE} not found. Run benchmark_runner.py first.")
        return None

    data = []
    with open(CSV_FILE, "r") as f:
        reader = csv.DictReader(f)
        for row in reader:
            data.append({
                "task": row["Task"],
                "threads": int(row["ThreadsOrWorkers"]),
                "time_ms": int(row["TimeMs"]),
                "peak_heap_mb": float(row["PeakHeapMb"]),
                "peak_rss_mb": float(row["PeakRssMb"]),
                "negative": int(row["Negative"]),
                "positive": int(row["Positive"]),
                "zero": int(row["Zero"]),
                "total": int(row["Total"]),
            })
    return data

def make_line_chart_svg(title, x_label, y_label, series_list, filename, width=700, height=450):
    """
    series_list: list of dicts:
       {"name": "...", "color": "#...", "points": [(x, y), ...]}
    """
    margin_l = 80
    margin_r = 40
    margin_t = 60
    margin_b = 60
    plot_w = width - margin_l - margin_r
    plot_h = height - margin_t - margin_b

    all_x = [p[0] for s in series_list for p in s["points"]]
    all_y = [p[1] for s in series_list for p in s["points"]]
    if not all_x or not all_y:
        return

    x_vals = sorted(list(set(all_x)))
    max_y = max(all_y) * 1.15
    if max_y == 0:
        max_y = 1

    def get_x_px(val):
        idx = x_vals.index(val)
        if len(x_vals) == 1:
            return margin_l + plot_w / 2
        return margin_l + idx * (plot_w / (len(x_vals) - 1))

    def get_y_px(val):
        return margin_t + plot_h - (val / max_y) * plot_h

    svg = []
    svg.append(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" width="{width}" height="{height}" style="background-color: #0f172a; font-family: -apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Helvetica, Arial, sans-serif;">')
    
    # Title
    svg.append(f'<text x="{width/2}" y="36" fill="#f8fafc" font-size="18" font-weight="bold" text-anchor="middle">{title}</text>')

    # Grid & Y-ticks
    grid_count = 5
    for i in range(grid_count + 1):
        y_val = max_y * (i / grid_count)
        y_px = get_y_px(y_val)
        svg.append(f'<line x1="{margin_l}" y1="{y_px}" x2="{width - margin_r}" y2="{y_px}" stroke="#334155" stroke-dasharray="3,3" stroke-width="1"/>')
        val_str = f"{y_val:.1f}" if max_y < 10 else f"{int(y_val):,}"
        svg.append(f'<text x="{margin_l - 12}" y="{y_px + 4}" fill="#94a3b8" font-size="12" text-anchor="end">{val_str}</text>')

    # X-ticks & labels
    for x_val in x_vals:
        x_px = get_x_px(x_val)
        svg.append(f'<line x1="{x_px}" y1="{margin_t}" x2="{x_px}" y2="{margin_t + plot_h}" stroke="#1e293b" stroke-width="1"/>')
        svg.append(f'<text x="{x_px}" y="{margin_t + plot_h + 24}" fill="#94a3b8" font-size="12" text-anchor="middle">{x_val}</text>')

    # Axes
    svg.append(f'<line x1="{margin_l}" y1="{margin_t + plot_h}" x2="{width - margin_r}" y2="{margin_t + plot_h}" stroke="#64748b" stroke-width="2"/>')
    svg.append(f'<line x1="{margin_l}" y1="{margin_t}" x2="{margin_l}" y2="{margin_t + plot_h}" stroke="#64748b" stroke-width="2"/>')

    # Axis Titles
    svg.append(f'<text x="{width/2}" y="{height - 15}" fill="#cbd5e1" font-size="13" font-weight="600" text-anchor="middle">{x_label}</text>')
    svg.append(f'<text x="-{margin_t + plot_h/2}" y="24" fill="#cbd5e1" font-size="13" font-weight="600" text-anchor="middle" transform="rotate(-90)">{y_label}</text>')

    # Series lines & markers
    for s in series_list:
        color = s["color"]
        points = s["points"]
        path_d = []
        for i, (xv, yv) in enumerate(points):
            px, py = get_x_px(xv), get_y_px(yv)
            if i == 0:
                path_d.append(f"M {px} {py}")
            else:
                path_d.append(f"L {px} {py}")
        svg.append(f'<path d="{" ".join(path_d)}" fill="none" stroke="{color}" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>')

        for xv, yv in points:
            px, py = get_x_px(xv), get_y_px(yv)
            svg.append(f'<circle cx="{px}" cy="{py}" r="5" fill="#0f172a" stroke="{color}" stroke-width="3"/>')
            val_fmt = f"{yv:.2f}" if max_y < 10 else f"{int(yv):,}"
            svg.append(f'<text x="{px}" y="{py - 10}" fill="{color}" font-size="11" font-weight="bold" text-anchor="middle">{val_fmt}</text>')

    # Legend if > 1 series
    if len(series_list) > 1:
        leg_x = margin_l + 20
        leg_y = margin_t + 20
        for i, s in enumerate(series_list):
            item_y = leg_y + i * 22
            svg.append(f'<rect x="{leg_x}" y="{item_y - 10}" width="14" height="14" fill="{s["color"]}" rx="3"/>')
            svg.append(f'<text x="{leg_x + 22}" y="{item_y + 2}" fill="#e2e8f0" font-size="12">{s["name"]}</text>')

    svg.append('</svg>')
    out_path = os.path.join(CHARTS_DIR, filename)
    with open(out_path, "w") as f:
        f.write("\n".join(svg))
    print(f"Generated chart: {out_path}")

def make_bar_chart_svg(title, x_label, y_label, categories, values, colors, filename, width=700, height=450):
    margin_l = 80
    margin_r = 40
    margin_t = 60
    margin_b = 90
    plot_w = width - margin_l - margin_r
    plot_h = height - margin_t - margin_b

    max_y = max(values) * 1.15
    if max_y == 0: max_y = 1

    bar_count = len(categories)
    slot_w = plot_w / bar_count
    bar_w = slot_w * 0.55

    svg = []
    svg.append(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" width="{width}" height="{height}" style="background-color: #0f172a; font-family: -apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Helvetica, Arial, sans-serif;">')
    
    # Title
    svg.append(f'<text x="{width/2}" y="36" fill="#f8fafc" font-size="18" font-weight="bold" text-anchor="middle">{title}</text>')

    # Grid
    grid_count = 5
    for i in range(grid_count + 1):
        y_val = max_y * (i / grid_count)
        y_px = margin_t + plot_h - (y_val / max_y) * plot_h
        svg.append(f'<line x1="{margin_l}" y1="{y_px}" x2="{width - margin_r}" y2="{y_px}" stroke="#334155" stroke-dasharray="3,3" stroke-width="1"/>')
        svg.append(f'<text x="{margin_l - 12}" y="{y_px + 4}" fill="#94a3b8" font-size="12" text-anchor="end">{int(y_val):,}</text>')

    # Axes
    svg.append(f'<line x1="{margin_l}" y1="{margin_t + plot_h}" x2="{width - margin_r}" y2="{margin_t + plot_h}" stroke="#64748b" stroke-width="2"/>')
    svg.append(f'<line x1="{margin_l}" y1="{margin_t}" x2="{margin_l}" y2="{margin_t + plot_h}" stroke="#64748b" stroke-width="2"/>')

    # Bars
    for i, (cat, val, col) in enumerate(zip(categories, values, colors)):
        x_center = margin_l + i * slot_w + slot_w / 2
        bar_x = x_center - bar_w / 2
        bar_h = (val / max_y) * plot_h
        bar_y = margin_t + plot_h - bar_h

        svg.append(f'<rect x="{bar_x}" y="{bar_y}" width="{bar_w}" height="{bar_h}" fill="{col}" rx="4"/>')
        svg.append(f'<text x="{x_center}" y="{bar_y - 8}" fill="#f8fafc" font-size="12" font-weight="bold" text-anchor="middle">{val:,} ms</text>')
        svg.append(f'<text x="{x_center}" y="{margin_t + plot_h + 20}" fill="#cbd5e1" font-size="11" text-anchor="middle">{cat}</text>')

    # Axis Titles
    svg.append(f'<text x="{width/2}" y="{height - 20}" fill="#94a3b8" font-size="13" font-weight="600" text-anchor="middle">{x_label}</text>')
    svg.append(f'<text x="-{margin_t + plot_h/2}" y="24" fill="#cbd5e1" font-size="13" font-weight="600" text-anchor="middle" transform="rotate(-90)">{y_label}</text>')

    svg.append('</svg>')
    out_path = os.path.join(CHARTS_DIR, filename)
    with open(out_path, "w") as f:
        f.write("\n".join(svg))
    print(f"Generated chart: {out_path}")

def main():
    rows = read_data()
    if not rows:
        return

    # 1. Task 1a charts
    t1a = [r for r in rows if r["task"] == "Task1a"]
    t1a.sort(key=lambda x: x["threads"])
    if t1a:
        # Time
        time_points = [(r["threads"], r["time_ms"]) for r in t1a]
        make_line_chart_svg("Task 1a: Execution Time vs Thread Count", "Threads", "Execution Time (ms)",
                            [{"name": "Execution Time", "color": "#38bdf8", "points": time_points}],
                            "task1a_execution_time.svg")

        # Speedup relative to 1 thread
        base_t = t1a[0]["time_ms"]
        speedup_points = [(r["threads"], base_t / r["time_ms"]) for r in t1a]
        ideal_points = [(r["threads"], min(r["threads"], 14)) for r in t1a]
        make_line_chart_svg("Task 1a: Parallel Speedup vs Thread Count", "Threads", "Speedup (relative to 1 thread)",
                            [{"name": "Measured Speedup", "color": "#10b981", "points": speedup_points},
                             {"name": "Linear Ideal (Capped at 14 Cores)", "color": "#f59e0b", "points": ideal_points}],
                            "task1a_speedup.svg")

        # Peak Memory
        heap_points = [(r["threads"], r["peak_heap_mb"]) for r in t1a]
        rss_points = [(r["threads"], r["peak_rss_mb"]) for r in t1a]
        make_line_chart_svg("Task 1a: Peak Memory Usage vs Thread Count", "Threads", "Memory (MB)",
                            [{"name": "Peak Heap", "color": "#a855f7", "points": heap_points},
                             {"name": "Process RSS", "color": "#ec4899", "points": rss_points}],
                            "task1a_peak_memory.svg")

    # 2. Task 1b comparison
    t1b_v1 = [r for r in rows if r["task"].startswith("Task1b_v1")]
    t1b_v2 = [r for r in rows if r["task"] == "Task1b_v2"]
    t1b_v3 = [r for r in rows if r["task"] == "Task1b_v3"]
    if t1b_v1 and t1b_v2 and t1b_v3:
        cats = ["V1 (Run 1)\nUnsync", "V1 (Run 2)\nUnsync", "V1 (Run 3)\nUnsync", "V2 (Lock/Mutex)\nSynchronized", "V3 (Per-Thread)\nLocal Counters"]
        vals = [t1b_v1[0]["time_ms"], t1b_v1[1]["time_ms"], t1b_v1[2]["time_ms"], t1b_v2[0]["time_ms"], t1b_v3[0]["time_ms"]]
        cols = ["#ef4444", "#ef4444", "#ef4444", "#f97316", "#10b981"]
        make_bar_chart_svg("Task 1b: Execution Time Comparison (14 Threads)", "Synchronization Strategy", "Time (ms)",
                           cats, vals, cols, "task1b_comparison.svg")

    # 3. Task 1c charts
    t1c = [r for r in rows if r["task"] == "Task1c"]
    t1c.sort(key=lambda x: x["threads"])
    if t1c:
        time_points = [(r["threads"], r["time_ms"]) for r in t1c]
        make_line_chart_svg("Task 1c: Execution Time vs Worker Count", "Workers", "Execution Time (ms)",
                            [{"name": "Execution Time", "color": "#06b6d4", "points": time_points}],
                            "task1c_execution_time.svg")

        heap_points = [(r["threads"], r["peak_heap_mb"]) for r in t1c]
        rss_points = [(r["threads"], r["peak_rss_mb"]) for r in t1c]
        make_line_chart_svg("Task 1c: Peak Memory Usage vs Worker Count", "Workers", "Memory (MB)",
                            [{"name": "Peak Heap", "color": "#a855f7", "points": heap_points},
                             {"name": "Process RSS", "color": "#ec4899", "points": rss_points}],
                            "task1c_peak_memory.svg")

    # 4. Task 2 charts
    t2 = [r for r in rows if r["task"] == "Task2"]
    t2.sort(key=lambda x: x["threads"])
    if t2:
        time_points = [(r["threads"], r["time_ms"]) for r in t2]
        make_line_chart_svg("Task 2: Execution Time vs Thread Count (8 Files)", "Threads", "Execution Time (ms)",
                            [{"name": "Execution Time", "color": "#3b82f6", "points": time_points}],
                            "task2_execution_time.svg")

        base_t = t2[0]["time_ms"]
        speedup_points = [(r["threads"], base_t / r["time_ms"]) for r in t2]
        ideal_points = [(r["threads"], r["threads"]) for r in t2]
        make_line_chart_svg("Task 2: Parallel Speedup vs Thread Count", "Threads", "Speedup",
                            [{"name": "Measured Speedup", "color": "#10b981", "points": speedup_points},
                             {"name": "Linear Ideal", "color": "#f59e0b", "points": ideal_points}],
                            "task2_speedup.svg")

    print("\nAll charts successfully generated in charts/ folder!")

if __name__ == "__main__":
    main()
