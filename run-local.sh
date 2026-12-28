#!/bin/sh
# macOS에서 Neo4j와 서버를 켠다. 끄면(Ctrl+C 또는 종료 신호) 둘 다 멈춘다.
# 비밀값은 Keychain에만 두고 파일로 남기지 않는다.
set -eu
cd "$(dirname "$0")"

secret() {
  security find-generic-password -s knowledge-graph -a "$1" -w 2>/dev/null
}

secret_or_new() {
  secret "$1" || {
    security add-generic-password -s knowledge-graph -a "$1" -w "$(openssl rand -hex 32)"
    secret "$1"
  }
}

port=${SERVER_PORT:-8080}
if curl -s -o /dev/null --max-time 5 "http://127.0.0.1:$port"; then
  echo "$port 포트를 이미 쓰고 있습니다. 서버가 켜져 있는지 확인해 주세요." >&2
  exit 1
fi

NEO4J_PASSWORD=$(secret_or_new neo4j-password)
DEVICE_TOKEN=$(secret_or_new device-token)
SPRING_NEO4J_AUTHENTICATION_PASSWORD=$NEO4J_PASSWORD
export NEO4J_PASSWORD DEVICE_TOKEN SPRING_NEO4J_AUTHENTICATION_PASSWORD

if NOTION_TOKEN=$(secret notion-token) && NOTION_DATA_SOURCE_ID=$(secret notion-inbox-id); then
  export NOTION_TOKEN NOTION_DATA_SOURCE_ID
else
  unset NOTION_TOKEN NOTION_DATA_SOURCE_ID
  echo "Notion 연결 정보가 없어 수집하지 않고 서버만 켭니다. README의 'Notion 연결'을 확인해 주세요."
fi

if ! docker info >/dev/null 2>&1; then
  echo "Docker가 켜지기를 기다립니다."
  docker desktop start >/dev/null 2>&1 || true
  tries=0
  until docker info >/dev/null 2>&1; do
    tries=$((tries + 1))
    if [ "$tries" -ge 60 ]; then
      echo "Docker가 켜지지 않아 서버를 켜지 못했습니다." >&2
      exit 1
    fi
    sleep 5
  done
fi

# 켜 둔 채로 다시 빌드해도 실행 중인 파일이 바뀌지 않게 따로 복사해서 쓴다.
./gradlew -q --no-daemon bootJar
rm -f build/running.jar
cp build/libs/knowledge-graph-sync.jar build/running.jar

server=
stop() {
  trap '' INT TERM
  if [ -n "$server" ]; then
    kill "$server" 2>/dev/null || true
    wait "$server" 2>/dev/null || true
  fi
  docker compose stop
}
trap stop EXIT
trap 'exit 0' INT TERM

docker compose up -d --wait
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -Xmx512m -jar build/running.jar &
server=$!
wait "$server"
