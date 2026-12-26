#!/usr/bin/env bash
# Prepares central logging after "docker compose --profile logs up -d --wait": keyword fields, 7 day retention
# and the Kibana data view with two saved searches. Safe to run again.
set -euo pipefail
cd "$(dirname "$0")/.."
es() { docker compose exec -T elasticsearch curl -fsS -H 'content-type: application/json' "$@"; echo; }
es -X PUT http://127.0.0.1:9200/_ilm/policy/learning -d '{"policy":{"phases":{"hot":{"actions":{}},"delete":{"min_age":"7d","actions":{"delete":{}}}}}}'
es -X PUT http://127.0.0.1:9200/_index_template/learning -d '{"index_patterns":["learning-logs-*"],"template":{
  "settings":{"number_of_replicas":0,"index.lifecycle.name":"learning"},
  "mappings":{"dynamic_templates":[{"text":{"match_mapping_type":"string","match_pattern":"regex","match":"^(message|stack_trace)$","mapping":{"type":"text"}}},
    {"keywords":{"match_mapping_type":"string","mapping":{"type":"keyword","ignore_above":1024}}}]}}}'
docker compose exec -T kibana curl -fsS -H 'kbn-xsrf: true' 'http://127.0.0.1:5601/api/saved_objects/_import?overwrite=true' \
  -F 'file=@-;filename=learning.ndjson' < infra/kibana/learning.ndjson
echo
