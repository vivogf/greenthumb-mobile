#!/usr/bin/env bash
# Самопроверка grep-правил scripts/check-ios.sh (VAL-GATE-002, VAL-GATE-003) и паритета
# InfoPlist.strings (VAL-RELEASE-008).
#
#   1. чистый прогон `check-ios.sh --grep-only` — exit 0;
#   2. для каждого правила — одна подставка в iosMain, должно упасть ровно это правило;
#   3. легальный код (NSURLSession внутри core/network, println без ключа,
#      слово в //-комментарии) — правило не срабатывает;
#   4. подставки удалены, гейт снова зелёный.
#
# Подставки живут в дереве только на время прогона (trap удаляет их) и не
# компилируются: скрипт не запускает gradle.

set -u
cd "$(dirname "${BASH_SOURCE[0]}")/.." || exit 1

IOS_PKG="shared/src/iosMain/kotlin/site/xmpp/greenthumb"
PROBE_DIR="$IOS_PKG/greenthrubprobes"
NET_DIR_PROBE="$IOS_PKG/core/network/IosNetworkLegalProbe.kt"
# Swift-подставки: папки iosApp/iosApp и "iosApp/Preview Content" создаются и удаляются;
# остальной iosApp не трогается (rmdir непустой папки молча не срабатывает).
SWIFT_DIR="iosApp"

PASS=0
FAIL=0
CREATED=""

STRINGS_BACKUP=""
restore_strings() {
  [ -n "$STRINGS_BACKUP" ] || return 0
  cp "$STRINGS_BACKUP/en.strings" iosApp/GreenThumb/en.lproj/InfoPlist.strings
  cp "$STRINGS_BACKUP/ru.strings" iosApp/GreenThumb/ru.lproj/InfoPlist.strings
}

cleanup() {
  local f
  while IFS= read -r f; do [ -n "$f" ] && rm -f "$f"; done <<< "$CREATED"
  rmdir "$PROBE_DIR" "$SWIFT_DIR/Preview Content" "$SWIFT_DIR/iosApp" "$SWIFT_DIR" 2>/dev/null || true
}
trap 'cleanup; restore_strings; [ -n "$STRINGS_BACKUP" ] && rm -rf "$STRINGS_BACKUP"' EXIT INT TERM

write_probe() {
  if [ -e "$1" ]; then
    echo "ABORT: подставка $1 уже существует (прошлый прогон не убрался)."
    exit 2
  fi
  mkdir -p "$(dirname "$1")"
  cat > "$1"
  CREATED="$CREATED
$1"
}

drop_probes() { cleanup; CREATED=""; }
run_grep() { bash scripts/check-ios.sh --grep-only 2>&1; }
count_rule() { printf '%s\n' "$1" | grep -c "^     $2[[:space:]]"; }
ok()  { PASS=$((PASS+1)); echo "  PASS: $1"; }
bad() { FAIL=$((FAIL+1)); echo "  FAIL: $1"; }

expect_hit() {
  id="$1"; other="$2"; desc="$3"
  out=$(run_grep); rc=$?
  echo "$out" | sed 's/^/  | /'
  drop_probes
  if [ "$rc" -eq 0 ]; then
    bad "$id ($desc): ожидался ненулевой exit, получен 0"
  elif [ "$(count_rule "$out" "$id")" -lt 1 ]; then
    bad "$id ($desc): exit $rc, но строк-попаданий $id нет"
  elif [ "$(count_rule "$out" "$other")" -gt 0 ]; then
    bad "$id ($desc): сработало и постороннее правило $other"
  else
    ok "$id ($desc): exit $rc"
  fi
}

expect_clean() {
  desc="$1"
  out=$(run_grep); rc=$?
  echo "$out" | sed 's/^/  | /'
  drop_probes
  if [ "$rc" -eq 0 ]; then ok "не сработало ($desc)"; else bad "ложное срабатывание ($desc): exit $rc"; fi
}

echo "== 1. чистый прогон =="
out=$(run_grep); rc=$?
echo "$out" | sed 's/^/  | /'
[ "$rc" -eq 0 ] && ok "чистое дерево: exit 0" || bad "чистое дерево: exit $rc"

echo
echo "== 2. K1i — NSURLSession вне core/network (VAL-GATE-002) =="
write_probe "$PROBE_DIR/NsUrlSessionProbe.kt" <<'EOF'
package site.xmpp.greenthumb.greenthrubprobes

import platform.Foundation.NSURL

fun bypass(url: NSURL) = platform.Foundation.NSURLSession.sharedSession.dataTaskWithURL(url)
EOF
expect_hit K1i K6i "NSURLSession.dataTaskWithURL в iosMain"

write_probe "$PROBE_DIR/NsUrlConnectionProbe.kt" <<'EOF'
package site.xmpp.greenthumb.greenthrubprobes

import platform.Foundation.NSURLConnection
EOF
expect_hit K1i K6i "import NSURLConnection в iosMain"

write_probe "$PROBE_DIR/KtorBypassProbe.kt" <<'EOF'
package site.xmpp.greenthumb.greenthrubprobes

val client = io.ktor.client.HttpClient(io.ktor.client.engine.darwin.Darwin)
EOF
expect_hit K1i K6i "свой HttpClient(Darwin) в iosMain"

echo
echo "== 3. K6i — лог ключеподобного значения (VAL-GATE-003) =="
write_probe "$PROBE_DIR/NsLogKeyProbe.kt" <<'EOF'
package site.xmpp.greenthumb.greenthrubprobes

fun leak(recoveryKey: String) = platform.Foundation.NSLog("key %@", recoveryKey)
EOF
expect_hit K6i K1i "NSLog(recoveryKey)"

write_probe "$PROBE_DIR/PrintlnKeyProbe.kt" <<'EOF'
package site.xmpp.greenthumb.greenthrubprobes

fun leak(secret: String) = println("secret=$secret")
EOF
expect_hit K6i K1i "println(secret)"

write_probe "$PROBE_DIR/TokenHexProbe.kt" <<'EOF'
package site.xmpp.greenthumb.greenthrubprobes

fun leak(deviceTokenHex: String, keys: List<String>) = println("apns $deviceTokenHex $keys")
EOF
expect_hit K6i K1i "println(deviceTokenHex, keys)"

echo
echo "== 4. легальный код =="
write_probe "$NET_DIR_PROBE" <<'EOF'
package site.xmpp.greenthumb.core.network

fun legal() = platform.Foundation.NSURLSession.sharedSession
EOF
expect_clean "NSURLSession внутри core/network"

write_probe "$PROBE_DIR/LegalLogProbe.kt" <<'EOF'
package site.xmpp.greenthumb.greenthrubprobes

fun legal(count: Int) = println("plants: $count") // NSURLSession recoveryKey
EOF
expect_clean "println без ключа + запрещённые слова в // -комментарии"

echo
echo "== 5. Swift в iosApp и пути с пробелом =="
# Папка с пробелом сортируется раньше нарушителя: движок не должен на ней споткнуться.
write_probe "$SWIFT_DIR/Preview Content/PreviewHelper.swift" <<'EOF'
import Foundation
EOF
write_probe "$SWIFT_DIR/iosApp/NetProbe.swift" <<'EOF'
import Foundation

func bypass(_ u: URL) { URLSession.shared.dataTask(with: u).resume() }
EOF
expect_hit K1i K6i "Swift URLSession.dataTask(with:) + папка 'Preview Content'"

write_probe "$SWIFT_DIR/Preview Content/LeakProbe.swift" <<'EOF'
import Foundation

func leak(recoveryKey: String) { NSLog("%@", recoveryKey) }
EOF
expect_hit K6i K1i "Swift NSLog(recoveryKey) в папке с пробелом"

write_probe "$PROBE_DIR/Key Probe.kt" <<'EOF'
package site.xmpp.greenthumb.greenthrubprobes

fun leak(apiKey: String) = println("//dbg $apiKey")
EOF
expect_hit K6i K1i "println с // внутри строки, файл с пробелом в имени"

write_probe "$PROBE_DIR/KtorAliasProbe.kt" <<'EOF'
package site.xmpp.greenthumb.greenthrubprobes

import io.ktor.client.HttpClient as Client
EOF
expect_hit K1i K6i "import-алиас Ktor HttpClient"

write_probe "$PROBE_DIR/LegalWordsProbe.kt" <<'EOF'
package site.xmpp.greenthumb.greenthrubprobes

import io.ktor.client.HttpClientConfig

fun legal(n: Int) = println("The monkey ate a turkey; Tokenizer done: $n entries")
EOF
expect_clean "monkey / turkey / Tokenizer — не ключи; import HttpClientConfig — не клиент"
echo
echo "== 5b. паритет InfoPlist.strings (VAL-RELEASE-008) =="
# Файлы правятся на время случая; копии в STRINGS_BACKUP, cleanup возвращает их на место.
STRINGS_BACKUP=$(mktemp -d)
cp iosApp/GreenThumb/en.lproj/InfoPlist.strings "$STRINGS_BACKUP/en.strings"
cp iosApp/GreenThumb/ru.lproj/InfoPlist.strings "$STRINGS_BACKUP/ru.strings"

expect_strings_fail() {
  desc="$1"; needle="$2"
  out=$(run_grep); rc=$?
  echo "$out" | sed 's/^/  | /'
  restore_strings
  if [ "$rc" -eq 0 ]; then
    bad "$desc: ожидался ненулевой exit, получен 0"
  elif ! printf '%s\n' "$out" | grep -q "FAIL: .*${needle}"; then
    bad "$desc: exit $rc, но в FAIL-строке нет '${needle}'"
  else
    ok "$desc: exit $rc, назван ${needle}"
  fi
}

grep -v 'NSHumanReadableCopyright' "$STRINGS_BACKUP/ru.strings" > iosApp/GreenThumb/ru.lproj/InfoPlist.strings
expect_strings_fail "ru без якоря" "NSHumanReadableCopyright"

printf '"GTProbeOnlyInEn" = "x";\n' >> iosApp/GreenThumb/en.lproj/InfoPlist.strings
expect_strings_fail "ключ только в en" "ru.lproj/InfoPlist.strings lacks key(s) of en: GTProbeOnlyInEn"

for lang in en ru; do printf '"CFBundleDisplayName" = "GreenThumb";\n' >> "iosApp/GreenThumb/$lang.lproj/InfoPlist.strings"; done
expect_strings_fail "CFBundleDisplayName в .strings" "overrides CFBundleDisplayName"

if cmp -s "$STRINGS_BACKUP/en.strings" iosApp/GreenThumb/en.lproj/InfoPlist.strings \
  && cmp -s "$STRINGS_BACKUP/ru.strings" iosApp/GreenThumb/ru.lproj/InfoPlist.strings; then
  ok "InfoPlist.strings восстановлены байт в байт"
else
  bad "InfoPlist.strings не восстановлены"
fi
drop_probes
echo
echo "== 6. чистый прогон после уборки =="
out=$(run_grep); rc=$?
echo "$out" | sed 's/^/  | /'
[ "$rc" -eq 0 ] && ok "после уборки: exit 0" || bad "после уборки: exit $rc"

echo
echo "== ИТОГ: PASS=$PASS FAIL=$FAIL =="
[ "$FAIL" -eq 0 ]
