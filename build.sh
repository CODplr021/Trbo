#!/bin/sh
set -e
rm -rf out && mkdir -p out/classes
javac --release 17 -d out/classes src/*.java
jar --create --file out/TurboPoly.jar --main-class Main -C out/classes .
