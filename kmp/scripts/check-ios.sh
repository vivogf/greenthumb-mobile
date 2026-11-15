#!/usr/bin/env bash
# iOS-гейт kmp-кода (architecture §9). Android/JVM-гейт — отдельно: scripts/check.sh.
#
# Использование:
#   bash scripts/check-ios.sh               полный гейт (грепы, версии, Kotlin/Native, iosTest, сборка Debug)
#   bash scripts/check-ios.sh --grep-only   только iOS grep-правила и паритет InfoPlist.strings (быстро, без gradle)
#   bash scripts/check-ios.sh --release     полный гейт + сборка Release для симулятора
#   GT_IOS_SIM_UDID=<udid> bash scripts/check-ios.sh
#                                           iosTest и сборки на этом симуляторе (обязателен для
#                                           полного гейта; для --grep-only не нужен)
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
#   1b. InfoPlist.strings parity: iosApp/GreenThumb/{en,ru}.lproj/InfoPlist.strings — одинаковые
#      ключи (недостающий ключ назван), якорь NSHumanReadableCopyright, без CFBundleDisplayName
#      (имя конфигурации даёт Info.plist) и без NS*UsageDescription.
#   2. version parity: MARKETING_VERSION / CURRENT_PROJECT_VERSION в iosApp/project.yml равны
#      versionName / versionCode в androidApp/build.gradle.kts (общая шкала kill-switch).
#   3. gradle: :shared:compileKotlinIosArm64 :shared:iosSimulatorArm64Test
#   4. xcodegen generate + xcodebuild Debug (scripts/ios-build.sh); в собранном Info.plist —
#      bundle id конфигурации и версии из шага 2; в собранном .app — иконка AppIcon, цвет
#      LaunchBackground, CFBundleLocalizations [en, ru], InfoPlist.strings en/ru (как в 1b) и
#      PrivacyInfo.xcprivacy (NSPrivacyTracking=false, причины UserDefaults/FileTimestamp/SystemBootTime/DiskSpace);
#      тексты Debug-швов Crashlytics (GTTestCrash, GTCrashlyticsCollection) есть в Debug-бинаре.
#      Виджет (architecture §7): PlugIns/GreenThumbWidget.appex с bundle id <app>.widget, App Group
#      и схемой ссылок своей конфигурации (схема чужой конфигурации в бинаре отсутствует), без
#      Kotlin-фреймворка (otool -L без Shared, nm -gU без kfun:/Kotlin).
#   5. Swift-тесты виджета: xcodebuild test -scheme GreenThumbWidgetTests (декодирование схемы v1,
#      таймлайн, рендеры ImageRenderer) на GT_IOS_SIM_UDID; нужен ** TEST SUCCEEDED ** и > 0 тестов.
#   6. (--release) то же для Release; тексты Debug-швов в Release-бинаре отсутствуют, есть
#      GreenThumb.app.dSYM, в логе сборки прошла фаза Crashlytics upload-symbols.
#
# Симулятор: iosTest идёт внутри загруженного GT_IOS_SIM_UDID (shared/build.gradle.kts:
# standalone = false) — в `simctl spawn --standalone` нет Metal, и CoreImage (QR) не работает.
# Поэтому скрипт загружает только этот симулятор (`simctl bootstatus -b`), если он выключен;
# xcodebuild build симулятор не загружает.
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
RELEASE=0
for arg in "$@"; do
  case "$arg" in
    --grep-only) GREP_ONLY=1 ;;
    --release) RELEASE=1 ;;
    -h|--help) sed -n '2,10p' "$0"; exit 0 ;;
    *) echo "unknown option: $arg (supported: --grep-only, --release)"; exit 2 ;;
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
    if ! xcrun simctl bootstatus "${GT_IOS_SIM_UDID}" -b > /dev/null; then
      echo "FAIL: could not boot ${GT_IOS_SIM_UDID} for iosTest."
      return 1
    fi
    export GT_IOS_SIM_UDID
  else
    echo "FAIL: set GT_IOS_SIM_UDID — iosTest runs inside a booted simulator (CoreImage needs Metal)."
    return 1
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

# The value of a sed -E expression that must match exactly one line of the file; empty otherwise.
# The Gradle expressions are anchored at the line end, so an expression such as
# `versionName = "0.8.2" + suffix` gives no value and the parity step fails.
single_value() {
  local file="$1" expr="$2" values
  values=$(sed -n -E "$expr" "$file")
  [ "$(printf '%s' "$values" | grep -c .)" = "1" ] && printf '%s' "$values"
}

ANDROID_VERSION_NAME=""
ANDROID_VERSION_CODE=""

version_parity() {
  local gradle=androidApp/build.gradle.kts yml=iosApp/project.yml ios_name ios_code
  echo "== version parity: ${yml} vs ${gradle} =="
  ANDROID_VERSION_NAME=$(single_value "$gradle" 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([^"]+)"[[:space:]]*(\/\/.*)?$/\1/p')
  ANDROID_VERSION_CODE=$(single_value "$gradle" 's/^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*([0-9]+)[[:space:]]*(\/\/.*)?$/\1/p')
  ios_name=$(single_value "$yml" 's/^[[:space:]]*MARKETING_VERSION:[[:space:]]*"?([^"[:space:]]+)"?.*/\1/p')
  ios_code=$(single_value "$yml" 's/^[[:space:]]*CURRENT_PROJECT_VERSION:[[:space:]]*"?([^"[:space:]]+)"?.*/\1/p')
  echo "  Android: versionName=${ANDROID_VERSION_NAME:-?} versionCode=${ANDROID_VERSION_CODE:-?}"
  echo "  iOS:     MARKETING_VERSION=${ios_name:-?} CURRENT_PROJECT_VERSION=${ios_code:-?}"
  if [ -z "$ANDROID_VERSION_NAME" ] || [ -z "$ANDROID_VERSION_CODE" ] || [ -z "$ios_name" ] || [ -z "$ios_code" ]; then
    echo "FAIL: version parity — each value must appear exactly once in its file."
    return 1
  fi
  if [ "$ANDROID_VERSION_NAME" != "$ios_name" ] || [ "$ANDROID_VERSION_CODE" != "$ios_code" ]; then
    echo "FAIL: version parity — iOS and Android versions differ."
    return 1
  fi
  echo "OK: version parity."
}

# Keys of a plist-like file (.strings, .plist, .xcprivacy), one per line, sorted; top-level keys of a
# .strings file are all its keys. Empty output when plutil cannot read the file.
plist_keys() {
  plutil -convert xml1 -o - "$1" 2>/dev/null | sed -n 's/^[[:space:]]*<key>\(.*\)<\/key>[[:space:]]*$/\1/p' | sort -u
}

INFOPLIST_LANGS=(en ru)
INFOPLIST_ANCHOR=NSHumanReadableCopyright

# check_infoplist_strings <dir>: <dir>/<lang>.lproj/InfoPlist.strings exist for en and ru with the same
# keys, carry the anchor key, and do not override CFBundleDisplayName or add permission texts.
check_infoplist_strings() {
  local dir="$1" lang other file keys failed=0 missing
  for lang in "${INFOPLIST_LANGS[@]}"; do
    file="${dir}/${lang}.lproj/InfoPlist.strings"
    if [ ! -f "$file" ] || ! plutil -lint "$file" > /dev/null 2>&1; then
      echo "  FAIL: ${file} is missing or not a valid .strings file"
      failed=1
      continue
    fi
    keys=$(plist_keys "$file")
    echo "  ${lang}.lproj/InfoPlist.strings keys: $(printf '%s' "$keys" | tr '\n' ' ')"
    if ! printf '%s\n' "$keys" | grep -qx "$INFOPLIST_ANCHOR"; then
      echo "  FAIL: ${lang}.lproj/InfoPlist.strings has no ${INFOPLIST_ANCHOR}"
      failed=1
    fi
    if printf '%s\n' "$keys" | grep -qx 'CFBundleDisplayName'; then
      echo "  FAIL: ${lang}.lproj/InfoPlist.strings overrides CFBundleDisplayName (Info.plist names each configuration)"
      failed=1
    fi
    if printf '%s\n' "$keys" | grep -q '^NS.*UsageDescription$'; then
      echo "  FAIL: ${lang}.lproj/InfoPlist.strings has a permission text: $(printf '%s\n' "$keys" | grep '^NS.*UsageDescription$' | tr '\n' ' ')"
      failed=1
    fi
  done
  [ "$failed" = "0" ] || return 1
  for lang in "${INFOPLIST_LANGS[@]}"; do
    for other in "${INFOPLIST_LANGS[@]}"; do
      [ "$lang" = "$other" ] && continue
      missing=$(comm -23 <(plist_keys "${dir}/${lang}.lproj/InfoPlist.strings") <(plist_keys "${dir}/${other}.lproj/InfoPlist.strings"))
      if [ -n "$missing" ]; then
        echo "  FAIL: ${other}.lproj/InfoPlist.strings lacks key(s) of ${lang}: $(printf '%s' "$missing" | tr '\n' ' ')"
        failed=1
      fi
    done
  done
  return "$failed"
}

infoplist_strings_parity() {
  echo "== InfoPlist.strings parity (en, ru) =="
  if check_infoplist_strings iosApp/GreenThumb; then
    echo "OK: InfoPlist.strings en and ru have the same keys."
    return 0
  fi
  echo "FAIL: InfoPlist.strings parity."
  return 1
}

# Required-reason API categories the app declares (architecture §11; DiskSpace because the bundled
# SQLite links statfs/fstatfs); a missing one fails the build check.
PRIVACY_REASONS=(
  "NSPrivacyAccessedAPICategoryUserDefaults=CA92.1"
  "NSPrivacyAccessedAPICategoryFileTimestamp=C617.1"
  "NSPrivacyAccessedAPICategorySystemBootTime=35F9.1"
  "NSPrivacyAccessedAPICategoryDiskSpace=E174.1"
)

# check_release_bundle <app>: icon, launch colour, localizations, privacy manifest in the built app.
check_release_bundle() {
  local app="$1" plist="$1/Info.plist" privacy="$1/PrivacyInfo.xcprivacy" failed=0 actual entry category reason i n found
  actual=$(plutil -extract CFBundleIcons.CFBundlePrimaryIcon.CFBundleIconName raw "$plist" 2>/dev/null)
  if [ "$actual" = "AppIcon" ] && [ -f "$app/Assets.car" ]; then
    echo "  built app icon=${actual} (Assets.car)"
  else
    echo "  FAIL: built app icon=${actual:-<missing>}, expected AppIcon in Assets.car"
    failed=1
  fi
  actual=$(plutil -extract UILaunchScreen.UIColorName raw "$plist" 2>/dev/null)
  if [ "$actual" = "LaunchBackground" ]; then
    echo "  built UILaunchScreen.UIColorName=${actual}"
  else
    echo "  FAIL: built UILaunchScreen.UIColorName=${actual:-<missing>}, expected LaunchBackground"
    failed=1
  fi
  actual=$(plutil -extract CFBundleLocalizations json -o - "$plist" 2>/dev/null)
  if [ "$actual" = '["en","ru"]' ]; then
    echo "  built CFBundleLocalizations=${actual}"
  else
    echo "  FAIL: built CFBundleLocalizations=${actual:-<missing>}, expected [\"en\",\"ru\"]"
    failed=1
  fi
  if plist_keys "$plist" | grep -q '^NS.*UsageDescription$'; then
    echo "  FAIL: built Info.plist has permission texts: $(plist_keys "$plist" | grep '^NS.*UsageDescription$' | tr '\n' ' ')"
    failed=1
  fi
  check_infoplist_strings "$app" || failed=1
  if [ ! -f "$privacy" ] || ! plutil -lint "$privacy" > /dev/null 2>&1; then
    echo "  FAIL: ${privacy} is missing or not a valid plist"
    return 1
  fi
  actual=$(plutil -extract NSPrivacyTracking raw "$privacy" 2>/dev/null)
  if [ "$actual" = "false" ]; then
    echo "  built PrivacyInfo.xcprivacy NSPrivacyTracking=false"
  else
    echo "  FAIL: built PrivacyInfo.xcprivacy NSPrivacyTracking=${actual:-<missing>}, expected false"
    failed=1
  fi
  n=$(plutil -extract NSPrivacyAccessedAPITypes raw "$privacy" 2>/dev/null)
  for entry in "${PRIVACY_REASONS[@]}"; do
    category="${entry%%=*}"
    reason="${entry#*=}"
    found=0
    for (( i = 0; i < ${n:-0}; i++ )); do
      [ "$(plutil -extract "NSPrivacyAccessedAPITypes.$i.NSPrivacyAccessedAPIType" raw "$privacy" 2>/dev/null)" = "$category" ] || continue
      if plutil -extract "NSPrivacyAccessedAPITypes.$i.NSPrivacyAccessedAPITypeReasons" json -o - "$privacy" 2>/dev/null | grep -qF "\"${reason}\""; then
        found=1
      fi
    done
    if [ "$found" = "1" ]; then
      echo "  built PrivacyInfo.xcprivacy ${category}=${reason}"
    else
      echo "  FAIL: built PrivacyInfo.xcprivacy lacks ${category} with ${reason}"
      failed=1
    fi
  done
  return "$failed"
}
# Debug-only seams of the Swift shell (-GTTestCrash, -GTCrashlyticsCollection, architecture §10.6):
# their texts are in the Debug binaries and absent from the Release ones. A Release build also has
# the app dSYM and runs the Crashlytics upload-symbols phase.
DEBUG_ONLY_TEXTS=("GTTestCrash" "GTCrashlyticsCollection" "GT test crash")

# check_crash_seams <Debug|Release> <app>
check_crash_seams() {
  local config="$1" app="$2" log="iosApp/build/logs/xcodebuild-$1.log" bins=() f text failed=0 dsym
  for f in "$app/GreenThumb" "$app"/*.dylib; do
    [ -f "$f" ] && bins+=("$f")
  done
  if [ "${#bins[@]}" -eq 0 ]; then
    echo "  FAIL: no app binary in ${app}"
    return 1
  fi
  for text in "${DEBUG_ONLY_TEXTS[@]}"; do
    if grep -a -q -F "$text" "${bins[@]}"; then
      if [ "$config" = "Debug" ]; then
        echo "  Debug binary has the test seam text \"${text}\""
      else
        echo "  FAIL: Release binary contains the Debug-only text \"${text}\""
        failed=1
      fi
    elif [ "$config" = "Debug" ]; then
      echo "  FAIL: Debug binary lacks \"${text}\" (the Release check would prove nothing)"
      failed=1
    else
      echo "  Release binary has no \"${text}\""
    fi
  done
  [ "$config" = "Release" ] || return "$failed"
  dsym="$(dirname "$app")/GreenThumb.app.dSYM"
  if [ -d "$dsym" ]; then
    echo "  Release dSYM: ${dsym#iosApp/build/DerivedData/}"
  else
    echo "  FAIL: no ${dsym} (DEBUG_INFORMATION_FORMAT must be dwarf-with-dsym)"
    failed=1
  fi
  if grep -q 'PhaseScriptExecution Crashlytics' "$log"; then
    echo "  Crashlytics upload-symbols phase ran:"
    grep -E '^(warning: )?Crashlytics upload-symbols|Successfully uploaded' "$log" | head -5 | sed 's/^/    /'
  else
    echo "  FAIL: the Crashlytics upload-symbols phase did not run in ${log}"
    failed=1
  fi
  return "$failed"
}
# widget_app_groups <binary>: the App Groups of the binary's __TEXT,__entitlements section, one per line.
# Simulator builds keep the entitlements plist there (codesign -d prints an empty dict for them), and the
# gate builds only for the simulator. segedit -extract copies exactly that section (otool -s prints it as
# hex). A missing section, a fat or unreadable binary, or a section that is not a plist returns 1, so a
# group string elsewhere in the binary never counts.
widget_app_groups() {
  local bin="$1" dir rc=0 i=0 group
  dir=$(mktemp -d) || return 1
  if ! segedit "$bin" -extract __TEXT __entitlements "$dir/entitlements.plist" >/dev/null 2>&1 \
    || ! plutil -lint -s "$dir/entitlements.plist" >/dev/null 2>&1; then
    rc=1
  else
    while group=$(/usr/libexec/PlistBuddy -c "Print :com.apple.security.application-groups:${i}" "$dir/entitlements.plist" 2>/dev/null); do
      printf '%s\n' "$group"
      i=$((i + 1))
    done
  fi
  rm -rf "$dir"
  return "$rc"
}
# check_widget_appex <Debug|Release> <app> <app bundle id>: the embedded widget extension has its
# configuration's bundle id, App Group and link scheme, and does not link the Kotlin framework.
check_widget_appex() {
  local config="$1" app="$2" app_id="$3" appex="$2/PlugIns/GreenThumbWidget.appex" bins=() f actual failed=0 own other n libs syms
  if [ ! -d "$appex" ]; then
    echo "  FAIL: no ${appex} (the app must embed the widget extension)"
    return 1
  fi
  actual=$(plutil -extract CFBundleIdentifier raw -o - "$appex/Info.plist" 2>/dev/null)
  if [ "$actual" = "${app_id}.widget" ]; then
    echo "  widget CFBundleIdentifier=${actual}"
  else
    echo "  FAIL: widget CFBundleIdentifier=${actual:-<missing>}, expected ${app_id}.widget"
    failed=1
  fi
  actual=$(plutil -extract GTAppGroup raw -o - "$appex/Info.plist" 2>/dev/null)
  if [ "$actual" = "group.${app_id}" ]; then
    echo "  widget Info.plist GTAppGroup=${actual}"
  else
    echo "  FAIL: widget Info.plist GTAppGroup=${actual:-<missing>}, expected group.${app_id}"
    failed=1
  fi
  for f in CFBundleShortVersionString CFBundleVersion; do
    if [ "$(plutil -extract "$f" raw -o - "$appex/Info.plist" 2>/dev/null)" != "$(plutil -extract "$f" raw -o - "$app/Info.plist" 2>/dev/null)" ]; then
      echo "  FAIL: widget ${f} differs from the app"
      failed=1
    fi
  done
  if ! actual=$(widget_app_groups "$appex/GreenThumbWidget"); then
    echo "  FAIL: no readable __TEXT,__entitlements section in ${appex}/GreenThumbWidget"
    failed=1
  elif [ "$actual" = "group.${app_id}" ]; then
    echo "  widget entitlements (__TEXT,__entitlements) App Group=${actual}"
  else
    echo "  FAIL: widget entitlements App Group=$(printf '%s' "${actual:-<missing>}" | tr '\n' ' '), expected group.${app_id}"
    failed=1
  fi
  for f in "$appex/GreenThumbWidget" "$appex"/*.dylib; do
    [ -f "$f" ] && bins+=("$f")
  done
  if [ "${#bins[@]}" -eq 0 ]; then
    echo "  FAIL: no widget binary in ${appex}"
    return 1
  fi
  if [ "$config" = "Debug" ]; then own="greenthumbdebug://plant/" other="greenthumb://"; else own="greenthumb://plant/" other="greenthumbdebug://"; fi
  if grep -a -q -F "$own" "${bins[@]}" && ! grep -a -q -F "$other" "${bins[@]}"; then
    echo "  widget binary has ${own} and no ${other}"
  else
    echo "  FAIL: widget binary must contain ${own} and not ${other}"
    failed=1
  fi
  n=0
  for f in "${bins[@]}"; do
    # An unreadable binary must fail the check, not count as "0 hits".
    libs=$(otool -L "$f") || { echo "  FAIL: otool -L $f"; failed=1; continue; }
    syms=$(nm -gU "$f" 2>/dev/null) || { echo "  FAIL: nm -gU $f"; failed=1; continue; }
    printf '%s\n' "$libs" | grep -q 'Shared' && n=$((n + 1))
    printf '%s\n' "$syms" | grep -q -E 'kfun:|Kotlin' && n=$((n + 1))
  done
  if [ "$n" = "0" ]; then
    echo "  widget does not link the Kotlin framework (otool -L, nm -gU: 0 hits in ${#bins[@]} file(s))"
  else
    echo "  FAIL: widget links the Kotlin framework (${n} hit(s) in otool -L / nm -gU)"
    failed=1
  fi
  return "$failed"
}

# xcode_build <Debug|Release>: build, then check the built Info.plist.
xcode_build() {
  local config="$1" plist xcent expected_id expected_name expected_scheme actual check key want failed=0
  bash scripts/ios-build.sh "$config" "${GT_IOS_SIM_UDID:-}" || return 1
  plist="iosApp/build/DerivedData/Build/Products/${config}-iphonesimulator/GreenThumb.app/Info.plist"
  xcent="iosApp/build/DerivedData/Build/Intermediates.noindex/GreenThumb.build/${config}-iphonesimulator/GreenThumb.build/GreenThumb.app-Simulated.xcent"
  if [ "$config" = "Debug" ]; then
    expected_id=com.greenthumbplantcare.debug expected_name="GreenThumb Debug" expected_scheme=greenthumbdebug
  else
    expected_id=com.greenthumbplantcare expected_name=GreenThumb expected_scheme=greenthumb
  fi
  local checks=(
    "CFBundleIdentifier=${expected_id}"
    "CFBundleDisplayName=${expected_name}"
    "CFBundleURLTypes.0.CFBundleURLSchemes.0=${expected_scheme}"
    "CFBundleShortVersionString=${ANDROID_VERSION_NAME}"
    "CFBundleVersion=${ANDROID_VERSION_CODE}"
  )
  for check in "${checks[@]}"; do
    key="${check%%=*}"
    want="${check#*=}"
    actual=$(plutil -extract "$key" raw "$plist" 2>/dev/null)
    if [ "$actual" = "$want" ]; then
      echo "  built Info.plist ${key}=${actual}"
    else
      echo "  FAIL: built Info.plist ${key}=${actual:-<missing>}, expected ${want}"
      failed=1
    fi
  done
  # The key contains dots, which plutil -extract reads as a key path.
  actual=$(/usr/libexec/PlistBuddy -c "Print :com.apple.security.application-groups:0" "$xcent" 2>/dev/null)
  if [ "$actual" = "group.${expected_id}" ]; then
    echo "  built entitlements App Group=${actual}"
  else
    echo "  FAIL: built entitlements App Group=${actual:-<missing>}, expected group.${expected_id}"
    failed=1
  fi
  check_release_bundle "iosApp/build/DerivedData/Build/Products/${config}-iphonesimulator/GreenThumb.app" || failed=1
  check_crash_seams "$config" "iosApp/build/DerivedData/Build/Products/${config}-iphonesimulator/GreenThumb.app" || failed=1
  check_widget_appex "$config" "iosApp/build/DerivedData/Build/Products/${config}-iphonesimulator/GreenThumb.app" "$expected_id" || failed=1
  return "$failed"
}

xcode_debug() { xcode_build Debug; }

# Swift tests of the widget extension (GreenThumbWidgetTests scheme; no Kotlin build).
widget_tests() {
  local log=iosApp/build/logs/xcodebuild-widget-tests.log executed rc
  mkdir -p iosApp/build/logs
  echo "== xcodebuild test -scheme GreenThumbWidgetTests → kmp/${log} =="
  ( cd iosApp && xcodebuild test \
      -project GreenThumb.xcodeproj \
      -scheme GreenThumbWidgetTests \
      -sdk iphonesimulator \
      -destination "id=${GT_IOS_SIM_UDID}" \
      -derivedDataPath build/DerivedData \
      -clonedSourcePackagesDirPath build/SPM ) > "$log" 2>&1
  rc=$?
  grep -E '^Test Case .*(passed|failed)' "$log" | sed 's/^/  /'
  executed=$(grep -E '^[[:space:]]*Executed [0-9]+ tests?' "$log" | tail -1 | sed -E 's/^[[:space:]]*Executed ([0-9]+).*/\1/')
  if [ "$rc" -ne 0 ] || ! grep -q -F '** TEST SUCCEEDED **' "$log" || [ "${executed:-0}" -eq 0 ]; then
    grep -E 'error:|\*\* TEST' "$log" | head -20
    echo "FAIL: widget Swift tests (exit ${rc}, executed ${executed:-0})"
    return 1
  fi
  echo "OK: widget Swift tests, ${executed} test(s), ** TEST SUCCEEDED **"
}
xcode_release() { xcode_build Release; }

# Sourced with GT_CHECK_IOS_LIB=1 (check-ios-selftest.sh): define the functions, run no step.
if [ "${GT_CHECK_IOS_LIB:-0}" = "1" ] && [ "${BASH_SOURCE[0]}" != "$0" ]; then
  return 0
fi

run_step "iOS grep rules (K1i, K6i)" ios_grep_rules
run_step "InfoPlist.strings parity (en = ru, anchor ${INFOPLIST_ANCHOR})" infoplist_strings_parity
if [ "$GREP_ONLY" = "1" ]; then
  print_summary
  exit 0
fi
run_step "version parity (iosApp/project.yml = androidApp/build.gradle.kts)" version_parity
run_step "gradle :shared:compileKotlinIosArm64 + :shared:iosSimulatorArm64Test" gradle_ios
run_step "xcodegen + xcodebuild Debug (simulator)" xcode_debug
run_step "xcodebuild test GreenThumbWidgetTests (Swift)" widget_tests
if [ "$RELEASE" = "1" ]; then
  run_step "xcodegen + xcodebuild Release (simulator)" xcode_release
fi
print_summary
exit 0
