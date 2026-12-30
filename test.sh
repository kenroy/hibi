#!/bin/bash
# Checks dates, seasons and links on the computer, and renders sample pages into out/preview/.
set -e
cd "$(dirname "$0")"
mkdir -p out/test
javac -encoding utf-8 -d out/test src/com/hibi/{Gfx,Astro,Wx,Daily,Pages}.java tools/Preview.java
java -Djava.awt.headless=true -cp out/test Preview out/preview
