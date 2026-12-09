#!/usr/bin/env bash
set -euo pipefail

image="ghcr.io/brf-tech/filex:slim-v0.62.1"

usage() {
  cat >&2 <<'USAGE'
Usage: scripts/filex-test-server.sh start|stop|env|start-pair|stop-pair|env-pair

Starts disposable filex v0.62.1 servers on 127.0.0.1. The single-server
commands use FILEX_IT_PORT (default 15212) and print FILEX_IT_URL,
FILEX_IT_TOKEN and FILEX_IT_ADMIN_PASSWORD. The pair commands use
FILEX_IT_PORT and FILEX_IT2_PORT (default 15213), keep fully separate
containers/data directories, and additionally print FILEX_IT2_URL,
FILEX_IT2_TOKEN and FILEX_IT2_ADMIN_PASSWORD for the second server.
USAGE
}

need() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "filex-test-server: missing required command: $1" >&2
    exit 127
  fi
}

json_field() {
  python3 -c 'import json,sys; print(json.load(sys.stdin).get(sys.argv[1]) or "")' "$1"
}

random_hex() {
  python3 -c 'import secrets,sys; print(secrets.token_hex(int(sys.argv[1])))' "$1"
}

container_exists() {
  local name="$1"
  docker container inspect "$name" >/dev/null 2>&1
}

container_running() {
  local name="$1"
  [[ "$(docker container inspect -f '{{.State.Running}}' "$name" 2>/dev/null || true)" == "true" ]]
}

wait_health() {
  local url="$1"
  local name="$2"
  local attempt
  for attempt in $(seq 1 120); do
    if curl -fsS --max-time 2 "$url/healthz" >/dev/null 2>&1; then
      return 0
    fi
    sleep 0.5
  done
  echo "filex-test-server: $url did not become healthy; container logs follow" >&2
  docker logs --tail 120 "$name" >&2 || true
  return 1
}

write_env_file() {
  local root="$1"
  local url="$2"
  local token="$3"
  local admin_password="$4"
  local env_file="$root/env"
  mkdir -p "$root"
  (
    umask 077
    printf 'FILEX_IT_URL=%s\n' "$url" > "$env_file.tmp"
    printf 'FILEX_IT_TOKEN=%s\n' "$token" >> "$env_file.tmp"
    printf 'FILEX_IT_ADMIN_PASSWORD=%s\n' "$admin_password" >> "$env_file.tmp"
    chmod 0600 "$env_file.tmp"
    mv "$env_file.tmp" "$env_file"
  )
}

mint_token() {
  local url="$1"
  local admin_password="$2"
  local login_answer session token_answer token
  login_answer="$(curl -fsS --max-time 10 \
    -H 'Content-Type: application/json' \
    -d "{\"email\":\"admin@local\",\"password\":\"$admin_password\"}" \
    "$url/api/auth/login")"
  session="$(printf '%s' "$login_answer" | json_field token)"
  if [[ -z "$session" ]]; then
    echo "filex-test-server: login did not return a session token" >&2
    return 1
  fi
  token_answer="$(curl -fsS --max-time 10 \
    -H "Authorization: Bearer $session" \
    -H 'Content-Type: application/json' \
    -d '{"label":"it","scopes":"read,write,delete"}' \
    "$url/api/tokens")"
  token="$(printf '%s' "$token_answer" | json_field token)"
  if [[ -z "$token" ]]; then
    echo "filex-test-server: /api/tokens did not return an API token" >&2
    return 1
  fi
  printf '%s' "$token"
}

start_one() {
  local port="$1"
  local name="filex-it-${port}"
  local root="${TMPDIR:-/tmp}/filex-it-${port}"
  local env_file="$root/env"
  local url="http://127.0.0.1:${port}"

  if container_exists "$name" && container_running "$name"; then
    if [[ ! -f "$env_file" ]]; then
      echo "filex-test-server: $name is already running but $env_file is missing" >&2
      exit 1
    fi
    wait_health "$url" "$name"
    return 0
  fi

  if container_exists "$name"; then
    if [[ ! -f "$env_file" ]]; then
      echo "filex-test-server: $name exists but $env_file is missing; remove the disposable container with: docker rm -f $name" >&2
      exit 1
    fi
    docker start "$name" >/dev/null
    wait_health "$url" "$name"
    return 0
  fi

  if ! docker image inspect "$image" >/dev/null 2>&1; then
    docker pull "$image" >/dev/null
  fi

  mkdir -p "$root/data" "$root/files"
  local admin_password secret_key
  admin_password="$(random_hex 16)"
  secret_key="$(random_hex 32)"

  local env_args=(
    -e "FILEX_LISTEN=:5212"
    -e "FILEX_DATA_DIR=/data"
    -e "FILEX_PUBLIC_URL=$url"
    -e "FILEX_ADMIN_EMAIL=admin@local"
    -e "FILEX_ADMIN_PASSWORD=$admin_password"
    -e "FILEX_SECRET_KEY=$secret_key"
    -e "FILEX_DEFAULT_STORAGE_DRIVER=local"
    -e "FILEX_DEFAULT_STORAGE_PATH=/srv/files"
    -e "FILEX_UPDATE_CHECK=0"
  )
  if [[ -n "${FILEX_PUSH_HOSTS:-}" ]]; then
    env_args+=( -e "FILEX_PUSH_HOSTS=$FILEX_PUSH_HOSTS" )
  fi

  if ! docker run -d \
    --name "$name" \
    -p "127.0.0.1:${port}:5212" \
    -m 384m \
    -v "$root/data:/data" \
    -v "$root/files:/srv/files" \
    "${env_args[@]}" \
    "$image" >/dev/null; then
    docker rm -f "$name" >/dev/null 2>&1 || true
    echo "filex-test-server: could not start $name on $url" >&2
    return 1
  fi

  wait_health "$url" "$name"
  local token
  token="$(mint_token "$url" "$admin_password")"
  write_env_file "$root" "$url" "$token" "$admin_password"
  echo "filex-test-server: $name ready at $url" >&2
}

stop_one() {
  local port="$1"
  local name="filex-it-${port}"
  if container_exists "$name" && container_running "$name"; then
    docker stop "$name" >/dev/null
  fi
}

print_env_file() {
  local prefix="$1"
  local root="$2"
  local env_file="$root/env"
  if [[ ! -f "$env_file" ]]; then
    echo "filex-test-server: $env_file does not exist; run start first" >&2
    exit 1
  fi
  local key value suffix
  while IFS='=' read -r key value; do
    case "$key" in
      FILEX_IT_URL) suffix='URL' ;;
      FILEX_IT_TOKEN) suffix='TOKEN' ;;
      FILEX_IT_ADMIN_PASSWORD) suffix='ADMIN_PASSWORD' ;;
      *) continue ;;
    esac
    printf 'export %s_%s=%q\n' "$prefix" "$suffix" "$value"
  done < "$env_file"
}

primary_port() {
  printf '%s' "${FILEX_IT_PORT:-15212}"
}

secondary_port() {
  printf '%s' "${FILEX_IT2_PORT:-15213}"
}

start_pair() {
  local first second
  first="$(primary_port)"
  second="$(secondary_port)"
  if [[ "$first" == "$second" ]]; then
    echo "filex-test-server: FILEX_IT_PORT and FILEX_IT2_PORT must differ" >&2
    exit 2
  fi
  start_one "$first"
  start_one "$second"
}

stop_pair() {
  local first second
  first="$(primary_port)"
  second="$(secondary_port)"
  stop_one "$first"
  stop_one "$second"
}

print_pair_env() {
  local first second
  first="$(primary_port)"
  second="$(secondary_port)"
  print_env_file FILEX_IT "${TMPDIR:-/tmp}/filex-it-${first}"
  print_env_file FILEX_IT2 "${TMPDIR:-/tmp}/filex-it-${second}"
}

case "${1:-}" in
  start)
    need docker
    need curl
    need python3
    start_one "$(primary_port)"
    ;;
  stop)
    need docker
    stop_one "$(primary_port)"
    ;;
  env)
    print_env_file FILEX_IT "${TMPDIR:-/tmp}/filex-it-$(primary_port)"
    ;;
  start-pair)
    need docker
    need curl
    need python3
    start_pair
    ;;
  stop-pair)
    need docker
    stop_pair
    ;;
  env-pair)
    print_pair_env
    ;;
  *) usage; exit 2 ;;
esac
