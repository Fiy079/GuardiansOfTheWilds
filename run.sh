#!/usr/bin/env bash
# Guardians of the Wilds - compile and run (Git Bash / Linux / macOS)
cd "$(dirname "$0")" || exit 1
mkdir -p out
javac -d out src/*.java || { echo "Compilation failed."; exit 1; }
java -cp out Main
