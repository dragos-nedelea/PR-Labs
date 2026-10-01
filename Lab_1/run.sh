#!/usr/bin/env bash
set -e

DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" >/dev/null 2>&1 && pwd )"
cd "$DIR"

JAR="lab1.jar"

if [ ! -f "$JAR" ]; then
    echo "Building JAR with Maven..."
    mvn clean package -DskipTests
    ln -sf target/concurrency-lab1-1.0.0.jar lab1.jar
fi

if [ "$#" -eq 0 ]; then
    java -jar "$JAR" help
    exit 0
fi

java -Xmx4g -jar "$JAR" "$@"
