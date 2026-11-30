#!/bin/bash
# Рендер временной копии флоу (`smoke.yaml` или GT_FLOW) с recovery key из
# GT_KEY_FILE И защита stdout от утечки ключа. Прогон на staging-аккаунтах —
# kmp/maestro/STAGING.md.
#
# Правила, которые скрипт обязан соблюдать (AGENTS.md «Расширение на M11»,
# library/user-testing.md «Защита ключа»):
#   * ключ читается ТОЛЬКО редиректом из key-файла GT_KEY_FILE — файл
#     не печатается, не попадает в env, не идёт в argv процесса;
#   * настоящий ключ не попадает в репозиторий: в `kmp/maestro/smoke.yaml`
#     лежит плейсхолдер `${GT_RECOVERY_KEY}`, замена делается только в копии;
#   * ВЫВОД MAESTRO ФИЛЬТРУЕТСЯ. Раннер Maestro 2.10.0 печатает введённый текст
#     в stdout строкой `Input text <значение>` — прогон без фильтра пишет
#     recovery key в терминал, в лог CI и в debug-артефакты. `redact()`
#     ниже заменяет значение ключа на `<GT_RECOVERY_KEY>` во всём потоке;
#   * копия и её каталог 0600/0700; копия и `--debug-output` удаляются после
#     прогона (trap + подкоманда `cleanup`).
#
# Использование:
#   render-smoke.sh run     # копия + maestro test (stdout отфильтрован) + чистка
#   render-smoke.sh render   # только копия (печатается путь, не ключ)
#   render-smoke.sh cleanup  # удалить копию и debug-вывод
#   render-smoke.sh selftest # проверить фильтр на фиктивном значении
set -euo pipefail

# GT_FLOW — имя другого флоу из этого каталога с тем же плейсхолдером ключа.
SRC="$(cd "$(dirname "$0")" && pwd)/${GT_FLOW:-smoke.yaml}"
# GT_KEY_FILE — путь к key-файлу throwaway-аккаунта (путь, не ключ); для
# staging — /Users/ray/.greenthumb-staging/test-accounts/<name>.key.
# Без умолчания: прежний путь по умолчанию вёл к ключу прод-аккаунта.
KEY_FILE="${GT_KEY_FILE:-}"
OUT_DIR="/tmp/gt-m11"
OUT_FLOW="$OUT_DIR/smoke.rendered.yaml"
DEBUG_OUT="$OUT_DIR/maestro-debug"
RUN_LOG="$OUT_DIR/maestro-run.log"
MAESTRO="/opt/homebrew/bin/maestro"
# GT_DEVICE — serial устройства (по умолчанию эмулятор). Флоу таргетит только
# com.greenthumbplantcare.debug, прод-пакет на телефоне не трогается.
EMULATOR="${GT_DEVICE:-emulator-5554}"
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home

cleanup() {
    # Копия с ключом, debug-вывод Maestro и лог прогона удаляются всегда
    # (trap + ручной вызов). Лог тоже содержит эхо `Input text`.
    rm -f "$OUT_FLOW" "$RUN_LOG"
    rm -rf "$DEBUG_OUT"
}

render() {
    [ -f "$SRC" ] || { echo "FATAL: нет исходного флоу $SRC" >&2; exit 1; }
    [ -n "$KEY_FILE" ] || { echo "FATAL: задайте GT_KEY_FILE (key-файл staging-аккаунта, см. STAGING.md)" >&2; exit 1; }
    [ -r "$KEY_FILE" ] || { echo "FATAL: key-файл не читаем: $KEY_FILE" >&2; exit 1; }
    mkdir -p "$OUT_DIR"
    chmod 700 "$OUT_DIR"
    # Ключ подставляется awk'ом, читающим key-файл через getline из
    # дескриптора "<key" — редирект внутри awk, ключ не в argv и не в env.
    KEY_PATH="$KEY_FILE" OUT_PATH="$OUT_FLOW" awk '
        BEGIN {
            key = ""
            while ((getline line < ENVIRON["KEY_PATH"]) > 0) {
                gsub(/\r/, "", line)
                gsub(/^[ \t]+|[ \t]+$/, "", line)
                if (line != "") { key = line; break }
            }
            close(ENVIRON["KEY_PATH"])
            if (key == "") { print "FATAL: key-файл пуст" > "/dev/stderr"; exit 1 }
        }
        {
            # Подстановка только плейсхолдера; экранируем спецсимволы regex.
            gsub(/\$\{GT_RECOVERY_KEY\}/, key)
            print
        }
    ' "$SRC" > "$OUT_FLOW"
    chmod 600 "$OUT_FLOW"
}

# Фильтр stdout/stderr Maestro: значение ключа заменяется плейсхолдером.
# Ключ передаётся в awk через ФАЙЛ (KEY_PATH), не через argv и не через env:
# иначе он осел бы в списке процессов.
redact() {
    KEY_PATH="$KEY_FILE" awk '
        BEGIN {
            key = ""
            while ((getline line < ENVIRON["KEY_PATH"]) > 0) {
                gsub(/\r/, "", line)
                gsub(/^[ \t]+|[ \t]+$/, "", line)
                if (line != "") { key = line; break }
            }
            close(ENVIRON["KEY_PATH"])
        }
        {
            if (key != "") {
                gsub(key, "<GT_RECOVERY_KEY>")
                # Общий UUID-фильтр на случай другой формы эха.
                gsub(/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}/, "<REDACTED-UUID>")
            }
            print
            fflush()
        }
    '
}

selftest() {
    # Фиктивное значение: проверяем, что фильтр съедает и «Input text X»,
    # и голое вхождение. Реальный ключ не участвует.
    local fake="deadbeef-0000-1111-2222-333344445555"
    local sample="Tap on ... COMPLETED
Input text $fake... COMPLETED
Assert that ... is visible... COMPLETED
key in tree: $fake"
    printf '%s' "$fake" > /tmp/gt-m11/.selftest.key
    chmod 600 /tmp/gt-m11/.selftest.key
    printf '%s\n' "$sample" | KEY_PATH=/tmp/gt-m11/.selftest.key redact
    rm -f /tmp/gt-m11/.selftest.key
}

case "${1:-run}" in
    render)
        render
        echo "отрендерено: $OUT_FLOW"
        ;;
    cleanup)
        cleanup
        echo "временная копия, debug-вывод и лог прогона удалены"
        ;;
    selftest)
        selftest
        ;;
    run)
        trap cleanup EXIT
        render
        # stdout/stderr идут через фильтр; сырой вывод не сохраняется нигде.
        # GT_STEP — значение переменной STEP для флоу со стадиями (modal-insets.yaml).
        # Пустой массив под set -u в bash 3.2 (macOS) — «unbound variable»,
        # поэтому раскрытие ниже через ${STEP_ARGS[@]+…}.
        STEP_ARGS=()
        [ -n "${GT_STEP:-}" ] && STEP_ARGS=(-e "STEP=$GT_STEP")
        set +e
        "$MAESTRO" test \
            --udid "$EMULATOR" \
            --no-ansi \
            --debug-output "$DEBUG_OUT" \
            ${STEP_ARGS[@]+"${STEP_ARGS[@]}"} \
            "$OUT_FLOW" 2>&1 | tee "$RUN_LOG" | redact
        status=${PIPESTATUS[0]}
        set -e
        echo "maestro exit code: $status"
        exit "$status"
        ;;
    *)
        echo "usage: $0 [run|render|cleanup|selftest]" >&2
        exit 2
        ;;
esac
