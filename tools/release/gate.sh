#!/usr/bin/env bash
# Gate rápido JVM para GastosApp (Robolectric + Compose UI Test + Room in-memory, sin emulador).
# Uso:
#   bash tools/release/gate.sh jvm [-c regex] [--online]
#   bash tools/release/gate.sh fast [-c regex] [--online]
set -uo pipefail

STAGE="jvm"
CASE_PATTERNS=()
MAX_CASES=5
OFFLINE_FLAG="--offline"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
GRADLE="./gradlew"
TEST_DIR="app/src/test/java/com/gastosapp/ui/e2e"
MAP_PATH="tools/release/cases-map.json"
RUN_LOG="tools/release/gate-runs.log"

while [[ $# -gt 0 ]]; do
  case "$1" in
    jvm|fast) STAGE="$1"; shift ;;
    -c|--cases) IFS=',' read -ra p <<< "$2"; CASE_PATTERNS+=("${p[@]}"); shift 2 ;;
    --max-cases) MAX_CASES="$2"; shift 2 ;;
    --online) OFFLINE_FLAG=""; shift ;;
    -h|--help) sed -n '2,5p' "$0"; exit 0 ;;
    *) echo "[GATE] argumento desconocido: $1" >&2; exit 2 ;;
  esac
done

cd "$ROOT" || exit 1
TMPDIR_GATE="${TMPDIR:-/tmp}"
GRADLE_FLAGS=(-q)
[[ -n "$OFFLINE_FLAG" ]] && GRADLE_FLAGS=("$OFFLINE_FLAG" -q)

fail() { echo "[GATE] ROJO: $*" >&2; exit 1; }

# --- catálogo derivado de los @Test en ui/e2e ---
declare -A CATALOG=()
catalog_total=0
while IFS= read -r -d '' f; do
  n=$(grep -cE '^[[:space:]]*@Test\b' "$f" || true)
  i=$(grep -cE '^[[:space:]]*@Ignore\b' "$f" || true)
  n=$(( n - i ))
  if [[ $n -gt 0 ]]; then
    base="$(basename "$f" .kt)"
    CATALOG["$base"]=$n
    catalog_total=$(( catalog_total + n ))
  fi
done < <(find "$TEST_DIR" -name '*Test.kt' -print0)
[[ $catalog_total -gt 0 ]] || fail "No se encontró ningún *Test.kt con @Test en $TEST_DIR."

expected_for() {
  local total=0 c
  for c in "$@"; do
    [[ -n "${CATALOG[$c]:-}" ]] || fail "cases-map apunta a $c, que no existe en $TEST_DIR."
    total=$(( total + CATALOG[$c] ))
  done
  echo "$total"
}

changed_files() {
  { git diff --name-only --cached 2>/dev/null; git diff --name-only 2>/dev/null; git diff --name-only HEAD~1 2>/dev/null; } \
    | grep -vE '^(warning|error|fatal):' | sed 's/\\/\//g' | sed '/^$/d' | sort -u
}

map_hit() {
  local k="$1" f="$2"
  if [[ "$k" == */ ]]; then [[ "$f" == "$k"* ]];
  elif [[ "$k" == *\* ]]; then [[ "$f" == "${k%\*}"* ]];
  else [[ "$f" == "$k" ]]; fi
}

resolve_from_map() {
  command -v python3 >/dev/null || fail "python3 es necesario para leer $MAP_PATH"
  local files picked=() file key case
  mapfile -t files < <(changed_files)
  [[ ${#files[@]} -eq 0 ]] && return 0
  for file in "${files[@]}"; do
    while IFS=$'\t' read -r key case; do
      [[ "$key" == _* ]] && continue
      if map_hit "$key" "$file"; then
        [[ -n "${CATALOG[$case]:-}" ]] || { echo "[GATE] aviso: $case no existe en $TEST_DIR" >&2; continue; }
        case " ${picked[*]-} " in *" $case "*) ;; *) picked+=("$case"); echo "[GATE] $file -> $case" >&2 ;; esac
      fi
    done < <(python3 - "$MAP_PATH" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
for k, v in d.items():
    if isinstance(k, str) and k.startswith("_"): continue
    for c in (v if isinstance(v, list) else []): print(f"{k}\t{c}")
PY
)
  done
  [[ ${#picked[@]} -eq 0 ]] && return 0
  if [[ ${#picked[@]} -gt $MAX_CASES ]]; then
    echo "[GATE] aviso: ${#picked[@]} casos mapeados, corro los primeros $MAX_CASES (--max-cases N)" >&2
    picked=("${picked[@]:0:$MAX_CASES}")
  fi
  printf '%s\n' "${picked[@]}"
}

resolve_cases() {
  local names=() p pat
  if [[ ${#CASE_PATTERNS[@]} -gt 0 ]]; then
    for pat in "${CASE_PATTERNS[@]}"; do
      for p in "${!CATALOG[@]}"; do
        [[ "$p" =~ $pat ]] && names+=("$p")
      done
    done
    mapfile -t names < <(printf '%s\n' "${names[@]}" 2>/dev/null | sed '/^$/d' | sort -u)
    [[ ${#names[@]} -gt 0 ]] || fail "El filtro -c '${CASE_PATTERNS[*]}' no matchea ningún caso de $TEST_DIR."
    printf '%s\n' "${names[@]}"
    return
  fi
  local mapped
  mapped="$(resolve_from_map)"
  if [[ -z "$mapped" ]]; then
    echo "[GATE] aviso: sin caso mapeado en cases-map.json para el diff actual; corro toda la suite UI JVM." >&2
    return 0
  fi
  printf '%s\n' "$mapped"
}

run_jvm_suite() {
  local classes=("$@") args=() start=$SECONDS expected=0 total_got
  if [[ ${#classes[@]} -eq 0 ]]; then
    args+=(--tests 'com.gastosapp.ui.e2e.*')
    expected=$catalog_total
  else
    local c
    for c in "${classes[@]}"; do
      args+=(--tests "com.gastosapp.ui.e2e.$c")
      expected=$(( expected + $(expected_for "$c") ))
    done
  fi
  rm -f app/build/test-results/testDebugUnitTest/TEST-com.gastosapp.ui.e2e.*.xml
  "$GRADLE" "${GRADLE_FLAGS[@]}" :app:testDebugUnitTest "${args[@]}" > "$TMPDIR_GATE/gastos_gate_jvm.log" 2>&1 \
    || { tail -80 "$TMPDIR_GATE/gastos_gate_jvm.log"; echo "[GATE] ROJO: Suite UI JVM roja." >&2; return 1; }
  total_got="$(python3 - <<'PY2'
import glob, re
n = 0
for f in glob.glob("app/build/test-results/testDebugUnitTest/TEST-com.gastosapp.ui.e2e.*.xml"):
    s = open(f).read()
    m = re.search(r'<testsuite[^>]*tests="(\d+)"[^>]*skipped="(\d+)"', s)
    if m:
        n += int(m.group(1)) - int(m.group(2))
print(n)
PY2
)"
  if [[ "$total_got" -ne "$expected" ]]; then
    echo "[GATE] ROJO: UI JVM corrió $total_got de $expected tests." >&2
    return 1
  fi
  echo "[GATE] jvm: $total_got tests OK en $(( SECONDS - start )) s"
}

start_ts=$(date '+%Y-%m-%dT%H:%M:%S')
start=$SECONDS
echo "[GATE] stage=$STAGE tests-en-catalogo=$catalog_total"

classes_file="$(mktemp)"
if ! resolve_cases > "$classes_file"; then
  rm -f "$classes_file"
  exit 1
fi
mapfile -t classes < "$classes_file"
rm -f "$classes_file"

if [[ ${#classes[@]} -gt 0 ]]; then
  cases_desc="$(IFS='+'; echo "${classes[*]}")"
else
  cases_desc="ALL"
fi

if run_jvm_suite "${classes[@]}"; then
  if [[ "$STAGE" == "fast" ]]; then
    "$GRADLE" "${GRADLE_FLAGS[@]}" :app:assembleDebug > "$TMPDIR_GATE/gastos_gate_apk.log" 2>&1 \
      || { tail -60 "$TMPDIR_GATE/gastos_gate_apk.log"; fail "Falló :app:assembleDebug."; }
    echo "[GATE] fast: APK debug OK en $(( SECONDS - start )) s"
  fi
  line="$start_ts stage=$STAGE casos=$cases_desc wall=$(( SECONDS - start ))s OK"
  echo "$line" >> "$RUN_LOG"
  echo "[GATE] $line"
  exit 0
fi

line="$start_ts stage=$STAGE casos=$cases_desc wall=$(( SECONDS - start ))s ROJO"
echo "$line" >> "$RUN_LOG"
echo "[GATE] $line"
exit 1
