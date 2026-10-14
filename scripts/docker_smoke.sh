#!/usr/bin/env bash
set -Eeuo pipefail

ROOT_DIR="$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"
RUN_ID="s19-smoke-${GITHUB_RUN_ID:-local}-$$"
PORT=""
IMAGE_IDS=()
CONTAINER_ID=""

choose_port() {
  python3 - <<'PY'
import socket

with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
    sock.bind(("127.0.0.1", 0))
    print(sock.getsockname()[1])
PY
}

cleanup() {
  set +e
  if [[ -n "${CONTAINER_ID}" ]]; then
    docker rm --force "${CONTAINER_ID}" >/dev/null 2>&1 || true
  fi
  if ((${#IMAGE_IDS[@]})); then
    for image in "${IMAGE_IDS[@]}"; do
      docker image rm --force "${image}" >/dev/null 2>&1 || true
    done
  fi
}
trap cleanup EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM

if ! command -v docker >/dev/null 2>&1; then
  printf '%s\n' 'Docker is required for scripts/docker_smoke.sh' >&2
  exit 127
fi
if ! command -v curl >/dev/null 2>&1; then
  printf '%s\n' 'curl is required for scripts/docker_smoke.sh' >&2
  exit 127
fi

wait_for_live() {
  local base_url="$1"
  local attempt
  for attempt in $(seq 1 60); do
    if curl --fail --silent --show-error --max-time 2 "${base_url}/health/live" >/dev/null; then
      return 0
    fi
    sleep 1
  done
  return 1
}

smoke_image() {
  local dockerfile="$1"
  local image="${RUN_ID}-$(basename "${dockerfile}" | tr '[:upper:]' '[:lower:]')"
  PORT="$(choose_port)"
  local base_url="http://127.0.0.1:${PORT}"
  local index_html asset_path

  IMAGE_IDS+=("${image}")
  printf 'Building %s as local-only image %s\n' "${dockerfile}" "${image}"
  docker build --pull=false --file "${ROOT_DIR}/${dockerfile}" --tag "${image}" "${ROOT_DIR}"

  CONTAINER_ID="$(docker run --detach --rm \
    --name "${image}" \
    --publish "127.0.0.1:${PORT}:10000" \
    --env PORT=10000 \
    --env RELAY_DATA_DIR=/tmp/relay-data \
    "${image}")"

  case "$(docker port "${CONTAINER_ID}" 10000/tcp)" in
    127.0.0.1:"${PORT}"|127.0.0.1:"${PORT}"-*) ;;
    *) printf 'Container is not bound to the loopback port: %s\n' "$(docker port "${CONTAINER_ID}" 10000/tcp)" >&2; return 1 ;;
  esac

  wait_for_live "${base_url}"
  for attempt in $(seq 1 60); do
    health_status="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}missing{{end}}' "${CONTAINER_ID}")"
    if [[ "${health_status}" == "healthy" ]]; then
      break
    fi
    if [[ "${health_status}" == "unhealthy" || "${health_status}" == "missing" ]]; then
      printf 'Container healthcheck is not healthy for %s: %s\n' "${dockerfile}" "${health_status}" >&2
      docker logs "${CONTAINER_ID}" >&2 || true
      return 1
    fi
    if ((attempt == 60)); then
      printf 'Container healthcheck did not become healthy for %s: %s\n' "${dockerfile}" "${health_status}" >&2
      docker logs "${CONTAINER_ID}" >&2 || true
      return 1
    fi
    sleep 1
  done
  curl --fail --silent --show-error --max-time 5 "${base_url}/health/ready" >/dev/null
  index_html="$(curl --fail --silent --show-error --max-time 5 "${base_url}/")"
  asset_paths=()
  while IFS= read -r asset_path; do
    [[ -n "${asset_path}" ]] && asset_paths+=("${asset_path}")
  done < <(printf '%s' "${index_html}" | python3 -c "import re, sys; print('\\n'.join(dict.fromkeys(re.findall(r'(?:src|href)=\"(\\.?/assets/[^\" ]+)\"', sys.stdin.read()))))")
  if ((${#asset_paths[@]} == 0)); then
    printf 'No static asset reference found in the live index for %s\n' "${dockerfile}" >&2
    return 1
  fi
  for asset_path in "${asset_paths[@]}"; do
    curl --fail --silent --show-error --max-time 5 "${base_url}/${asset_path#./}" >/dev/null
  done
  printf 'PASS %s: loopback, live, healthy, ready, index, and %s static assets\n' "${dockerfile}" "${#asset_paths[@]}"

  docker rm --force "${CONTAINER_ID}" >/dev/null
  CONTAINER_ID=""
}

smoke_image Dockerfile
smoke_image relay/Dockerfile
