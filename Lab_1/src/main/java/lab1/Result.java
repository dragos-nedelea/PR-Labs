package lab1;

public class Result {
    public long negative;
    public long positive;
    public long zero;

    public Result() {
        this.negative = 0;
        this.positive = 0;
        this.zero = 0;
    }

    public Result(long negative, long positive, long zero) {
        this.negative = negative;
        this.positive = positive;
        this.zero = zero;
    }

    public synchronized void add(Result other) {
        this.negative += other.negative;
        this.positive += other.positive;
        this.zero += other.zero;
    }

    public void addNeg() { negative++; }
    public void addPos() { positive++; }
    public void addZero() { zero++; }

    public long total() {
        return negative + positive + zero;
    }

    public boolean isCorrect(long expectedTotal) {
        return total() == expectedTotal;
    }

    @Override
    public String toString() {
        return String.format("Negative: %,d | Positive: %,d | Zero: %,d | Total: %,d",
                negative, positive, zero, total());
    }
}
