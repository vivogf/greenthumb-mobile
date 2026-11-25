# GreenThumb translation glossary

One core term has one translation per language, everywhere in the app: UI strings (`composeResources/values-*/strings.xml`), widget strings (`androidApp/src/main/res/values-*/strings.xml`, `data/WidgetStrings.kt`), and the species catalog tips. Later waves use the same rows in their own language tables.

Rules for every language:

- The brand «GreenThumb» stays untranslated.
- Buttons and chips use the shortest natural form.
- The user is addressed informally where the language allows a friendly app tone: es «tú», pt-BR «você», de «du», fr «vous» (the French app norm), it «tu», tr «sen», pl «ty», id «kamu». Ukrainian uses the polite plural «ви», the normal app tone for uk.
- Apostrophes in fr and it: typographic `’` (U+2019). Compose resources show a backslash before `'` literally, and Android widget resources need no escape for `’`.

## Wave 1 (en, ru, es, pt-BR, de, fr, it)

Each cell gives the verb, the noun or the label form that the app uses. The «journal label» row is the exact text of the journal row type (`journal_type*`).

| Term | en | ru | es | pt-BR | de | fr | it |
|---|---|---|---|---|---|---|---|
| plant | plant | растение | planta | planta | Pflanze | plante | pianta |
| water (verb) | water | полить | regar | regar | gießen | arroser | annaffiare |
| watering (noun) | watering | полив | riego | rega | Gießen | arrosage | annaffiatura |
| watered (journal label, `journal_typeWater`) | Watered | Полили | Riego | Rega | Gegossen | Arrosage | Annaffiatura |
| fertilize (verb) | fertilize | подкормить | abonar | adubar | düngen | fertiliser | concimare |
| fertilizing (noun) | fertilizing | подкормка | abonado | adubação | Düngen | fertilisation | concimazione |
| fertilized (journal label, `journal_typeFertilize`) | Fertilized | Подкормили | Abonado | Adubação | Gedüngt | Fertilisation | Concimazione |
| repot (verb) | repot | пересадить | trasplantar | replantar | umtopfen | rempoter | rinvasare |
| repotting (noun) | repotting | пересадка | trasplante | replantio | Umtopfen | rempotage | rinvaso |
| repotted (journal label, `journal_typeRepot`) | Repotted | Пересадили | Trasplante | Replantio | Umgetopft | Rempotage | Rinvaso |
| prune (verb) | prune | обрезать | podar | podar | schneiden | tailler | potare |
| pruning (noun) | pruning | обрезка | poda | poda | Rückschnitt | taille | potatura |
| pruned (journal label, `journal_typePrune`) | Pruned | Обрезали | Poda | Poda | Geschnitten | Taille | Potatura |
| postpone (verb, button) | Postpone | Отложить | Posponer | Adiar | Verschieben | Reporter | Rimanda |
| postponed (journal label, `journal_typePostpone`) | Postponed | Отложили | Pospuesto | Adiado | Verschoben | Reporté | Rimandato |
| soil moist | soil moist | почва влажная | tierra húmeda | solo úmido | Erde feucht | terre humide | terriccio umido |
| journal | journal | журнал | diario | diário | Tagebuch | journal | diario |
| note | note | заметка | nota | nota | Notiz | note | nota |
| reminder | reminder | напоминание | recordatorio | lembrete | Erinnerung | rappel | promemoria |
| recovery key | recovery key | ключ восстановления | clave de recuperación | chave de recuperação | Wiederherstellungsschlüssel | clé de récupération | chiave di recupero |
| key (short, after first use) | key | ключ | clave | chave | Schlüssel | clé | chiave |
| export | export | экспорт | exportar / exportación | exportar / exportação | exportieren / Export | exporter / export | esporta / esportazione |
| import | import | импорт | importar / importación | importar / importação | importieren / Import | importer / import | importa / importazione |
| season / winter mode | seasonal watering / winter mode | сезонный полив / зимний режим | riego estacional / modo invierno | rega sazonal / modo inverno | saisonales Gießen / Wintermodus | arrosage saisonnier / mode hiver | annaffiatura stagionale / modalità inverno |
| widget | widget | виджет | widget | widget | Widget | widget | widget |
| species | species | вид | especie | espécie | Art | espèce | specie |
| care | care | уход | cuidado | cuidado | Pflege | entretien | cura |
| due today | today | сегодня | hoy | hoje | heute | aujourd’hui | oggi |
| overdue | overdue | просрочено | atrasado | atrasado | überfällig | en retard | in ritardo |
| sign in / sign out | sign in / sign out | войти / выйти | iniciar sesión / cerrar sesión | entrar / sair | anmelden / abmelden | se connecter / se déconnecter | accedi / esci |
| diagnosis (photo check) | diagnosis | диагностика | diagnóstico | diagnóstico | Diagnose | diagnostic | diagnosi |
| identify (by photo) | identify | распознать | identificar | identificar | bestimmen | identifier | identificare |

## Where the terms are checked (VAL-I18N-035/036)

| Key | Term row |
|---|---|
| `journal_typeWater`, `journal_typeFertilize`, `journal_typeRepot`, `journal_typePrune` | journal labels |
| `plantDetails_postpone`, `plantDetails_postponeTitle`, `journal_typePostpone` | postpone / soil moist |
| `profile_recoveryKey`, `profile_recoveryKeyHint`, `login_yourRecoveryKey` | recovery key |
| `profile_dataExport`, `data_exportTitle`, `profile_dataImport`, `data_importTitle` | export, import |

`plantDetails_postponeTitle` («Is the soil still moist?») carries the soil word of the «soil moist» row in every wave (es tierra, pt-BR solo, de Erde, fr terre, it terriccio, tr toprak, pl ziemia, uk ґрунт, id tanah).

## Wave 2 (tr, pl, uk, id)

Each cell gives the verb, the noun or the label form that the app uses. The «journal label» row is the exact text of the journal row type (`journal_type*`).

| Term | tr | pl | uk | id |
|---|---|---|---|---|
| plant | bitki | roślina | рослина | tanaman |
| water (verb) | sula | podlewać | полити | siram |
| watering (noun) | sulama | podlewanie | полив | penyiraman |
| watered (journal label, `journal_typeWater`) | Sulandı | Podlano | Полив | Disiram |
| fertilize (verb) | gübrele | nawozić | підживити | beri pupuk |
| fertilizing (noun) | gübreleme | nawożenie | підживлення | pemupukan |
| fertilized (journal label, `journal_typeFertilize`) | Gübrelendi | Nawożono | Підживлення | Dipupuk |
| repot (verb) | saksıyı değiştir | przesadzać | пересадити | ganti pot |
| repotting (noun) | saksı değiştirme | przesadzanie | пересаджування | ganti pot |
| repotted (journal label, `journal_typeRepot`) | Saksısı değiştirildi | Przesadzono | Пересаджування | Ganti pot |
| prune (verb) | budama yap | przycinać | обрізати | pangkas |
| pruning (noun) | budama | przycinanie | обрізання | pemangkasan |
| pruned (journal label, `journal_typePrune`) | Budandı | Przycięto | Обрізання | Dipangkas |
| postpone (verb, button) | Ertele | Odłóż | Відкласти | Tunda |
| postponed (journal label, `journal_typePostpone`) | Ertelendi | Odłożono | Відкладено | Ditunda |
| soil moist | toprak nemli | ziemia wilgotna | ґрунт вологий | tanah masih lembap |
| journal | günlük | dziennik | журнал | jurnal |
| note | not | notatka | нотатка | catatan |
| reminder | hatırlatma | przypomnienie | нагадування | pengingat |
| recovery key | kurtarma anahtarı | klucz odzyskiwania | ключ відновлення | kunci pemulihan |
| key (short, after first use) | anahtar | klucz | ключ | kunci |
| export | dışa aktar / dışa aktarma | eksportować / eksport | експортувати / експорт | ekspor |
| import | içe aktar / içe aktarma | importować / import | імпортувати / імпорт | impor |
| season / winter mode | mevsimsel sulama / kış modu | podlewanie sezonowe / tryb zimowy | сезонний полив / зимовий режим | penyiraman musiman / mode musim dingin |
| widget | widget | widget | віджет | widget |
| species | tür | gatunek | вид | spesies |
| care | bakım | pielęgnacja | догляд | perawatan |
| due today | bugün | dziś | сьогодні | hari ini |
| overdue | gecikmiş | opóźnienie | прострочено | terlambat |
| sign in / sign out | giriş yap / çıkış yap | zalogować się / wylogować się | увійти / вийти | masuk / keluar |
| diagnosis (photo check) | tanı | diagnoza | діагностика | diagnosis |
| identify (by photo) | tanımla | rozpoznać | розпізнати | kenali |

## Catalog tip terms (wave 1)

Species catalog tips (`composeResources/files/species_catalog.json`, `tip.<lang>`) use these words. Common names appear only where the language has an established name; otherwise the app shows the English name, then the Latin one.

| Term | en | es | pt-BR | de | fr | it |
|---|---|---|---|---|---|---|
| potting mix | mix / soil | sustrato | substrato | Substrat / Erde | terreau | terriccio |
| pot | pot | maceta | vaso | Topf | pot | vaso |
| drainage hole | drainage hole | agujero de drenaje | furo de drenagem | Abzugsloch | trou de drainage | foro di drenaggio |
| bright indirect light (as `species_lightBrightIndirect`) | bright indirect light | luz brillante indirecta | luz indireta forte | helles, indirektes Licht | lumière vive indirecte | luce intensa indiretta |
| direct sun | direct sun | sol directo | sol direto | direkte Sonne | soleil direct | sole diretto |
| humidity | humidity | humedad ambiental | umidade do ar | Luftfeuchtigkeit | humidité ambiante | umidità ambientale |
| cactus mix | cactus mix | sustrato para cactus | substrato para cactos | Kakteenerde | terreau pour cactus | terriccio per cactacee |
| moss pole | moss pole | tutor de musgo | tutor de musgo | Moosstab | tuteur en mousse | tutore di muschio |
| toxic to pets | toxic to pets | tóxica para mascotas | tóxica para animais de estimação | giftig für Haustiere | toxique pour les animaux de compagnie | tossica per gli animali domestici |
| soft water | soft water | agua blanda | água mole | weiches Wasser | eau douce | acqua dolce |
| temperature | 15 C | 15 °C | 15 °C | 15 °C | 15 °C | 15 °C |
