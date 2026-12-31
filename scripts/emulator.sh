#!/usr/bin/env bash
set -eu
result=0
bash scripts/device.sh || result=1
bash scripts/shell-probe.sh || result=1
bash scripts/shizuku-ci.sh || result=1
exit "$result"
