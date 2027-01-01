#!/bin/bash

set -euo pipefail

# The last beep is in the second minute, as the app reads the sound minute by minute
ffmpeg \
  -y \
  -f lavfi -i "aevalsrc='0.3*sin(2*PI*440*t)*(between(t,2,3)+between(t,10,11)+between(t,70,71))':s=44100:d=75" \
  -ac 2 \
  -codec:a aac -b:a 16k \
  -fflags +bitexact -flags:a +bitexact \
  beeps.m4b
