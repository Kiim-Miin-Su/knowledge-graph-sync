#!/bin/sh
# 서버에서 실행한다. DB를 1분쯤 멈추고 덤프를 남긴다. 4주가 지난 덤프는 지운다.
set -eu
cd "$(dirname "$0")/.."
folder=$HOME/knowledge-graph-backup
file=$folder/$(date +%F).dump
mkdir -p "$folder"
chmod 700 "$folder"

trap 'docker compose start' EXIT
docker compose stop
docker compose run --rm --no-deps -T neo4j neo4j-admin database dump neo4j --to-stdout > "$file.part"
mv "$file.part" "$file"
find "$folder" -name '*.dump' -mtime +28 -delete
