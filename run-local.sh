#!/bin/sh
# macOS에서 Neo4j와 서버를 켠다. 비밀값은 Keychain에만 두고 파일로 남기지 않는다.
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

docker compose up -d --wait
exec ./gradlew bootRun
