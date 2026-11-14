#!/usr/bin/env bash
# iOS-гейт kmp-кода (architecture §9). Android/JVM-гейт — отдельно: scripts/check.sh.
#
# Использование:
#   bash scripts/check-ios.sh               полный гейт (грепы + Kotlin/Native компиляция + iosTest)
#   bash scripts/check-ios.sh --grep-only   только iOS grep-правила (быстро, без gradle)
#   GT_IOS_SIM_UDID=<udid> bash scripts/check-ios.sh
#                                           iosTest на этом симуляторе (иначе — дефолт Kotlin-плагина)
#
# Шаги (fail-fast: первый упавший шаг завершает прогон; в конце — сводка шагов):
#   1. iOS grep rules
#      K1i — сеть мимо core/network: K1 из check.sh, расширенный на нативные API
#            NSURLSession / URLSession / NSURLConnection / dataTaskWith / dataTask(with:)
#            (iosMain + Swift в iosApp). Не ловится: Data(contentsOf:) / dataWithContentsOfURL
#            (законны для локальных файлов).
#            Единственный путь в сеть — ApiClient (Ktor Darwin внутри core/network).
#      K6i — лог ключеподобных значений: NSLog / NSLogv / println / print / debugPrint /
#            os_log / dump в одной строке со словом recovery / secret / passw / token / key
#            (iosMain + Swift). Ключ восстановления никогда не попадает в лог.
#   2. gradle: :shared:compileKotlinIosArm64 :shared:iosSimulatorArm64Test
#
# Симулятор: Kotlin-плагин запускает тестовый бинарник через `simctl spawn --standalone`
# на GT_IOS_SIM_UDID — симулятор не загружается (уже загруженный тоже подходит). Скрипт
# сам симуляторы не загружает; будущие Xcode-шаги загружают не больше одного.
#
# Движок грепов — как в check.sh: // -комментарии пропускаются (кроме `//` внутри строк),
# блочные /* … */ — нет; тестовые исходники (src/*Test/, *Tests/) не сканируются.
# Ложное срабатывание — сузить regex здесь, не обходить правило в коде.
# Самопроверка правил: scripts/check-ios-selftest.sh.

set -u
cd "$(dirname "${BASH_SOURCE[0]}")/.." || exit 1

if [ -z "${JAVA_HOME:-}" ] || [ ! -x "${JAVA_HOME}/bin/java" ]; then
  JAVA_HOME="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
fi
export JAVA_HOME

GREP_ONLY=0
for arg in "$@"; do
  case "$arg" in
    --grep-only) GREP_ONLY=1 ;;
    -h|--help) sed -n '2,8p' "$0"; exit 0 ;;
    *) echo "unknown option: $arg (supported: --grep-only)"; exit 2 ;;
  esac
done

SUMMARY=()
GATE_START=$(date +%s)

print_summary() {
  echo
  echo "== check-ios summary =="
  local line
  for line in "${SUMMARY[@]}"; do
    echo "  $line"
  done
  echo "  total: $(( $(date +%s) - GATE_START ))s"
}

# run_step <name> <function>: шаг, его время и статус в сводку; первый провал — exit 1.
run_step() {
  local name="$1" fn="$2" start rc
  start=$(date +%s)
  "$fn"
  rc=$?
  if [ "$rc" -eq 0 ]; then
    SUMMARY+=("OK    ${name} ($(( $(date +%s) - start ))s)")
  else
    SUMMARY+=("FAIL  ${name} ($(( $(date +%s) - start ))s)")
    print_summary
    echo "FAIL: ${name}"
    exit 1
  fi
}

ios_grep_rules() {
  echo "== iOS grep rules (K1i, K6i) =="
  local hits failed n i path awk_rc
  # NUL-separated list: Xcode folders such as "Preview Content" contain spaces.
  local files=()
  while IFS= read -r -d '' path; do
    files+=("$path")
  done < <( { find shared/src -type f -name '*.kt' \( -path 'shared/src/ios*Main/*' -o -path 'shared/src/apple*Main/*' -o -path 'shared/src/native*Main/*' \) -print0 2>/dev/null
              [ -d iosApp ] && find iosApp -type f -name '*.swift' -not -path '*/build/*' -not -path '*Tests/*' -print0 2>/dev/null
            } )
  if [ "${#files[@]}" -eq 0 ]; then
    echo "OK: no iOS sources yet"
    return 0
  fi

  hits=$(awk '
    # Строка без хвостового //-комментария. `//` внутри строкового литерала
    # (в том числе `://` в URL) комментарием не считается.
    function code(s,   i, c, inStr) {
      inStr = 0
      for (i = 1; i < length(s); i++) {
        c = substr(s, i, 1)
        if (c == "\\") { i++; continue }
        if (c == "\"") { inStr = !inStr; continue }
        if (!inStr && c == "/" && substr(s, i + 1, 1) == "/") return substr(s, 1, i - 1)
      }
      return s
    }
    {
      line = code($0)

      # K1i — сеть мимо core/network. Как K1 в check.sh, плюс нативные API URL Loading System
      # (Kotlin видит их как NSURLSession…, Swift — как URLSession / dataTask(with:)).
      # Импорт этих API и Ktor HttpClient вне core/network — тоже нарушение (ловит import-алиасы).
      if (FILENAME !~ /core\/network\//) {
        isImport = (line ~ /^[[:space:]]*import[[:space:]]/)
        if (line ~ /URLSession|NSURLConnection|dataTaskWith|(dataTask|uploadTask|downloadTask)[[:space:]]*\(|io\.ktor\.client\.HttpClient([^[:alnum:]_]|$)/) print "K1i\t" FILENAME ":" FNR "\t" $0
        else if (!isImport && line ~ /HttpClient\(|io\.ktor\.client\.request|(^|[^[:alnum:]_])fetch\(|URLConnection/) print "K1i\t" FILENAME ":" FNR "\t" $0
      }

      # K6i — лог-вызов и ключеподобное слово в одной строке (вызов на нескольких строках
      # не ловится). "key" считается ключом отдельным словом или хвостом идентификатора
      # (recoveryKey, apiKey, API_KEY, keys), но не внутри слова (monkey); token — так же
      # (pushToken, deviceTokenHex, но не Tokenizer). Символьный литерал с кавычкой движок
      # строк не понимает: после них // может быть принят за комментарий.
      if (match(line, /(^|[^[:alnum:]_])(NSLog|NSLogv|println|print|debugPrint|os_log|dump)[[:space:]]*\(/)) {
        rest = substr(line, RSTART)
        low = tolower(rest)
        if (low ~ /recovery|secret|passw/ || rest ~ /(^|[^[:alnum:]_])[KkTt](ey|oken)s?([^a-z]|$)|[a-z0-9](Key|Token)s?([^a-z]|$)|_(KEY|TOKEN)/)
          print "K6i\t" FILENAME ":" FNR "\t" $0
      }
    }
  ' "${files[@]}")
  awk_rc=$?
  if [ "$awk_rc" -ne 0 ]; then
    echo "FAIL: grep engine (awk) exited ${awk_rc} — some iOS sources were not scanned."
    return 1
  fi

  local ids=(K1i K6i)
  local titles=(
    "network outside core/network (K1 + URLSession|NSURLConnection|dataTask(with:)|dataTaskWith)"
    "logging of key-like values (NSLog/println/print/os_log + recovery|secret|passw|token|key)"
  )
  failed=0
  for i in "${!ids[@]}"; do
    if [ -n "$hits" ]; then
      n=$(printf '%s\n' "$hits" | grep -c "^${ids[$i]}"$'\t')
    else
      n=0
    fi
    if [ "$n" = "0" ]; then
      echo "  ${ids[$i]} ${titles[$i]}: clean"
    else
      failed=1
      echo "  ${ids[$i]} ${titles[$i]}: ${n} hit(s)"
    fi
  done
  if [ -n "$hits" ]; then
    echo
    printf '%s\n' "$hits" | while IFS=$'\t' read -r id loc text; do
      echo "     ${id} ${loc}  ${text}"
    done
  fi
  echo
  if [ "$failed" = "1" ]; then
    echo "FAIL: iOS grep rules — hits above."
    return 1
  fi
  echo "OK: iOS grep rules clean."
  return 0
}

gradle_ios() {
  if [ -n "${GT_IOS_SIM_UDID:-}" ]; then
    if ! xcrun simctl list devices | grep -qF "(${GT_IOS_SIM_UDID})"; then
      echo "FAIL: GT_IOS_SIM_UDID=${GT_IOS_SIM_UDID} is not a simulator on this Mac."
      return 1
    fi
    echo "iosTest simulator: ${GT_IOS_SIM_UDID}"
    export GT_IOS_SIM_UDID
  else
    echo "iosTest simulator: Kotlin plugin default (GT_IOS_SIM_UDID not set)"
  fi
  local tasks=(:shared:compileKotlinIosArm64 :shared:iosSimulatorArm64Test --rerun)
  echo "== gradle: ${tasks[*]} =="
  ./gradlew --console=plain "${tasks[@]}"
  local rc=$?
  local results=shared/build/test-results/iosSimulatorArm64Test
  if [ "$rc" -eq 0 ] && [ ! -d "$results" ]; then
    echo "FAIL: no test results in ${results}."
    return 1
  fi
  if [ "$rc" -eq 0 ]; then
    # Число тестов из JUnit-XML: зелёный шаг без единого теста — тоже провал.
    local total
    total=$(cat "$results"/*.xml 2>/dev/null | grep -o '<testsuite [^>]*tests="[0-9]*"' | sed 's/.*tests="\([0-9]*\)"/\1/' | awk '{s+=$1} END {print s+0}')
    echo "iosTest: ${total} test(s) passed"
    if [ "$total" -eq 0 ]; then
      echo "FAIL: :shared:iosSimulatorArm64Test ran no tests."
      return 1
    fi
  fi
  return "$rc"
}

run_step "iOS grep rules (K1i, K6i)" ios_grep_rules
if [ "$GREP_ONLY" = "1" ]; then
  print_summary
  exit 0
fi
run_step "gradle :shared:compileKotlinIosArm64 + :shared:iosSimulatorArm64Test" gradle_ios
print_summary
exit 0
