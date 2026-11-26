package site.xmpp.greenthumb.ui.screens.login

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.login_importantNoRestore
import site.xmpp.greenthumb.ui.res.login_importantSaveIt
import site.xmpp.greenthumb.ui.res.login_importantText
import site.xmpp.greenthumb.ui.res.login_saveKeyWarningAccess
import site.xmpp.greenthumb.ui.res.login_saveKeyWarningLost
import site.xmpp.greenthumb.ui.res.login_saveKeyWarningOnly
import site.xmpp.greenthumb.ui.res.login_saveKeyWarningText

/**
 * Склейка предупреждающих сообщений login — пин оркестратора screen-login:
 *
 * RN-экран (`login.tsx:287-292`, `:322-330`) рендерит ФРАГМЕНТЫ внутри одного
 * Text: `importantText + ' ' + importantSaveIt(bold) + importantNoRestore` и
 * `saveKeyWarningText + saveKeyWarningOnly(bold) + ' ' + saveKeyWarningAccess
 * + ' ' + saveKeyWarningLost(bold) + '.'`.
 *
 * RN `login.importantNoRestore` в ru НАЧИНАЕТСЯ С ПРОБЕЛА (" — это…"), en —
 * без пробела ("— it's…"). CMP-ресурсы сохраняют значения 1:1 (i18n_check.py
 * сверяет тексты), но полагаться на сохранение начального пробела
 * рантайм-ридером НЕЛЬЗЯ — пробел/отступ на стыке фрагментов задаётся на
 * Kotlin-стороне ([ImportantMessageTest] фиксирует оба поведения).
 */

/**
 * Important-сообщение create-режима: [importantText] + [saveIt] + [noRestore].
 * В письменностях с пробелами между словами стыки получают ровно один пробел;
 * в китайско-японской строке пробелы не ставятся. Начальный пробел [noRestore]
 * (ru-ресурс) отрезается всегда, потому что Compose Resources не гарантируют
 * его сохранение.
 */
internal fun buildImportantMessage(
    importantText: String,
    saveIt: String,
    noRestore: String,
): String = joinWarningFragments(listOf(importantText, saveIt, noRestore))

/**
 * Сообщение предупреждения show-key: [warningText] + [onlyWay] + [access] +
 * [lost] + конечная пунктуация письменности (RN login.tsx:322-330 — точка
 * после bold-фрагмента; для CJK и деванагари — их собственный конец фразы).
 */
internal fun buildSaveKeyWarningMessage(
    warningText: String,
    onlyWay: String,
    access: String,
    lost: String,
): String {
    val joined = joinWarningFragments(listOf(warningText, onlyWay, access, lost))
    return if (endsWithSentenceMark(joined)) joined else joined + sentenceEnd(joined)
}

/**
 * Стык фрагментов по правилам письменности: CJK без пробелов, остальные через один пробел.
 * Перед фрагментом, который начинается с закрывающей пунктуации (tr «. Anahtarı…» после жирного «tek yolu»),
 * пробела нет.
 */
private fun joinWarningFragments(fragments: List<String>): String {
    val parts = fragments.map { it.trim() }.filter { it.isNotEmpty() }
    val separator = if (usesCjkScript(parts.joinToString(""))) "" else " "
    return parts.reduceOrNull { joined, part ->
        joined + (if (part.first() in CLOSING_PUNCTUATION) "" else separator) + part
    }.orEmpty()
}

private val CLOSING_PUNCTUATION = setOf('.', ',', ';', ':', '!', '?', '…', ')', '»', '।', '。', '、', '！', '？')

/** Han, хирагана и катакана не используют пробелы между словами; корейский хангыль использует. */
private fun usesCjkScript(text: String): Boolean = text.any { ch ->
    ch in '\u4E00'..'\u9FFF' || // CJK Unified Ideographs
        ch in '\u3040'..'\u30FF' || // хирагана + катакана
        ch in '\u3400'..'\u4DBF' // CJK Extension A
}

private fun usesDevanagari(text: String): Boolean = text.any { it in '\u0900'..'\u097F' }

private fun sentenceEnd(text: String): String = when {
    usesCjkScript(text) -> "。"
    usesDevanagari(text) -> "।"
    else -> "."
}

private fun endsWithSentenceMark(text: String): Boolean =
    text.lastOrNull() in setOf('.', '。', '！', '？', '!', '?', '…', '।')


// ---------------------------------------------------------------------------
// Composable-обёртки: ресурсы текущей локали → чистая склейка
// ---------------------------------------------------------------------------

/** Important-сообщение из ресурсов (create-режим, RN login.tsx:287-292). */
@Composable
internal fun buildImportantMessage(): String = buildImportantMessage(
    importantText = stringResource(Res.string.login_importantText),
    saveIt = stringResource(Res.string.login_importantSaveIt),
    noRestore = stringResource(Res.string.login_importantNoRestore),
)

/** Предупреждение show-key из ресурсов (RN login.tsx:322-330). */
@Composable
internal fun buildSaveKeyWarningMessage(): String = buildSaveKeyWarningMessage(
    warningText = stringResource(Res.string.login_saveKeyWarningText),
    onlyWay = stringResource(Res.string.login_saveKeyWarningOnly),
    access = stringResource(Res.string.login_saveKeyWarningAccess),
    lost = stringResource(Res.string.login_saveKeyWarningLost),
)
