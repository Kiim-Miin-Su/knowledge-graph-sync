#!/bin/sh
# Mac에서 실행한다. Keychain의 값을 서버의 .env로 보낸다. 값은 화면에 나오지 않는다.
# 사용법: cloud/send-secrets.sh ubuntu@서버주소
set -eu
host=${1:?서버 주소를 적어 주세요. 예: ubuntu@203.0.113.10}

secret() {
  security find-generic-password -s knowledge-graph -a "$1" -w
}

NEO4J_PASSWORD=$(secret neo4j-password)
DEVICE_TOKEN=$(secret device-token)
NOTION_TOKEN=$(secret notion-token)
NOTION_DATA_SOURCE_ID=$(secret notion-inbox-id)

printf '%s\n' \
  "COMPOSE_FILE=compose.yaml:compose.cloud.yaml" \
  "NEO4J_PASSWORD=$NEO4J_PASSWORD" \
  "DEVICE_TOKEN=$DEVICE_TOKEN" \
  "NOTION_TOKEN=$NOTION_TOKEN" \
  "NOTION_DATA_SOURCE_ID=$NOTION_DATA_SOURCE_ID" |
  ssh "$host" 'umask 077; cat > knowledge-graph-sync/.env'
echo "서버의 knowledge-graph-sync/.env에 저장했습니다."
