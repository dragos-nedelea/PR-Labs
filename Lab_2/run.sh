#!/usr/bin/env bash
set -e

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
JAR="$DIR/lab2.jar"

function build_project() {
    echo "==> Building Coffee Shop Project (Java 21 / Maven)..."
    (cd "$DIR" && mvn clean package -DskipTests)
    ln -sf target/coffee-shop-server-1.0.0.jar "$JAR"
    echo "==> Build successful: $JAR"
}

if [ ! -f "$JAR" ]; then
    build_project
fi

COMMAND="${1:-help}"
shift || true

case "$COMMAND" in
    build)
        build_project
        ;;
    server)
        exec java -jar "$JAR" server "$@"
        ;;
    client)
        exec java -jar "$JAR" client "$@"
        ;;
    provider)
        exec java -jar "$JAR" provider "$@"
        ;;
    py-client)
        exec python3 "$DIR/python/coffee_app.py" --role client "$@"
        ;;
    py-provider)
        exec python3 "$DIR/python/coffee_app.py" --role provider "$@"
        ;;
    test)
        exec python3 "$DIR/scripts/test_coffee_shop.py"
        ;;
    *)
        echo "Usage: ./run.sh [build | server | client | provider | py-client | py-provider | test] [args...]"
        echo ""
        echo "Examples:"
        echo "  ./run.sh build"
        echo "  ./run.sh server --port 8080 --workers 4"
        echo "  ./run.sh client --port 8080"
        echo "  ./run.sh provider --port 8080"
        echo "  ./run.sh py-client --port 8080"
        echo "  ./run.sh py-provider --port 8080"
        echo "  ./run.sh test"
        exit 1
        ;;
esac

