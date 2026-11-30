# GreenThumb translation glossary

One core term has one translation per language, everywhere in the app: UI strings (`composeResources/values-*/strings.xml`), widget strings (`androidApp/src/main/res/values-*/strings.xml`, `data/WidgetStrings.kt`), and the species catalog tips. Later waves use the same rows in their own language tables.

Rules for every language:

- The brand «GreenThumb» stays untranslated.
- Buttons and chips use the shortest natural form.
- The user is addressed informally where the language allows a friendly app tone: es «tú», pt-BR «você», de «du», fr «vous» (the French app norm), it «tu», tr «sen», pl «ty», id «kamu». Ukrainian uses the polite plural «ви», the normal app tone for uk. Japanese and Korean use concise polite app wording; Chinese uses direct concise wording; Hindi uses polite «आप» wording.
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

`plantDetails_postponeTitle` («Is the soil still moist?») carries the soil word of the «soil moist» row in every wave (es tierra, pt-BR solo, de Erde, fr terre, it terriccio, tr toprak, pl ziemia, uk ґрунт, id tanah, ja 土, ko 흙, zh-Hans 土壤, hi मिट्टी).

## Wave 2 (tr, pl, uk, id, ja, ko, zh-Hans, hi)

Each cell gives the verb, the noun or the label form that the app uses. The «journal label» row is the exact text of the journal row type (`journal_type*`).

| Term | tr | pl | uk | id | ja | ko | zh-Hans | hi |
|---|---|---|---|---|---|---|---|---|
| plant | bitki | roślina | рослина | tanaman | 植物 | 식물 | 植物 | पौधा |
| water (verb) | sula | podlewać | полити | siram | 水やりする | 물 주기 | 浇水 | पानी देना |
| watering (noun) | sulama | podlewanie | полив | penyiraman | 水やり | 물 주기 | 浇水 | पानी देना |
| watered (journal label, `journal_typeWater`) | Sulandı | Podlano | Полив | Disiram | 水やり | 물 줌 | 已浇水 | पानी दिया |
| fertilize (verb) | gübrele | nawozić | підживити | beri pupuk | 肥料を与える | 비료 주기 | 施肥 | खाद देना |
| fertilizing (noun) | gübreleme | nawożenie | підживлення | pemupukan | 肥料 | 비료 주기 | 施肥 | खाद देना |
| fertilized (journal label, `journal_typeFertilize`) | Gübrelendi | Nawożono | Підживлення | Dipupuk | 肥料 | 비료 줌 | 已施肥 | खाद दी |
| repot (verb) | saksıyı değiştir | przesadzać | пересадити | ganti pot | 植え替える | 분갈이하기 | 换盆 | गमला बदलना |
| repotting (noun) | saksı değiştirme | przesadzanie | пересаджування | ganti pot | 植え替え | 분갈이 | 换盆 | गमला बदलना |
| repotted (journal label, `journal_typeRepot`) | Saksısı değiştirildi | Przesadzono | Пересаджування | Ganti pot | 植え替え | 분갈이 | 已换盆 | गमला बदला |
| prune (verb) | budama yap | przycinać | обрізати | pangkas | 剪定する | 가지치기 | 修剪 | छँटाई करना |
| pruning (noun) | budama | przycinanie | обрізання | pemangkasan | 剪定 | 가지치기 | 修剪 | छँटाई |
| pruned (journal label, `journal_typePrune`) | Budandı | Przycięto | Обрізання | Dipangkas | 剪定 | 가지치기 | 已修剪 | छँटाई की |
| postpone (verb, button) | Ertele | Odłóż | Відкласти | Tunda | 延期 | 미루기 | 推迟 | टालें |
| postponed (journal label, `journal_typePostpone`) | Ertelendi | Odłożono | Відкладено | Ditunda | 延期 | 미룸 | 已推迟 | टाला गया |
| soil moist | toprak nemli | ziemia wilgotna | ґрунт вологий | tanah masih lembap | 土が湿っている | 흙이 촉촉함 | 土壤湿润 | मिट्टी नम है |
| journal | günlük | dziennik | журнал | jurnal | 記録 | 기록 | 记录 | इतिहास |
| note | not | notatka | нотатка | catatan | メモ | 메모 | 备注 | टिप्पणी |
| reminder | hatırlatma | przypomnienie | нагадування | pengingat | リマインダー | 알림 | 提醒 | अनुस्मारक |
| recovery key | kurtarma anahtarı | klucz odzyskiwania | ключ відновлення | kunci pemulihan | 回復キー | 복구 키 | 恢复密钥 | पुनर्प्राप्ति कुंजी |
| key (short, after first use) | anahtar | klucz | ключ | kunci | キー | 키 | 密钥 | कुंजी |
| export | dışa aktar / dışa aktarma | eksportować / eksport | експортувати / експорт | ekspor | エクスポート | 내보내기 | 导出 | निर्यात |
| import | içe aktar / içe aktarma | importować / import | імпортувати / імпорт | impor | インポート | 가져오기 | 导入 | आयात |
| season / winter mode | mevsimsel sulama / kış modu | podlewanie sezonowe / tryb zimowy | сезонний полив / зимовий режим | penyiraman musiman / mode musim dingin | 季節の水やり / 冬モード | 계절별 물 주기 / 겨울 모드 | 季节性浇水 / 冬季模式 | मौसमी पानी / शीतकालीन मोड |
| widget | widget | widget | віджет | widget | ウィジェット | 위젯 | 小组件 | विजेट |
| species | tür | gatunek | вид | spesies | 種 | 종 | 物种 | प्रजाति |
| care | bakım | pielęgnacja | догляд | perawatan | お手入れ | 관리 | 养护 | देखभाल |
| due today | bugün | dziś | сьогодні | hari ini | 今日 | 오늘 | 今天 | आज |
| overdue | gecikmiş | opóźnienie | прострочено | terlambat | 遅れ | 지연 | 逾期 | विलंबित |
| sign in / sign out | giriş yap / çıkış yap | zalogować się / wylogować się | увійти / вийти | masuk / keluar | ログイン / ログアウト | 로그인 / 로그아웃 | 登录 / 退出登录 | प्रवेश / बाहर निकलें |
| diagnosis (photo check) | tanı | diagnoza | діагностика | diagnosis | 診断 | 진단 | 诊断 | निदान |
| identify (by photo) | tanımla | rozpoznać | розпізнати | kenali | 特定 | 식별 | 识别 | पहचान |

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

## Catalog tip terms (wave 2a)

Species catalog tips for tr, pl and uk use these words. Common names are lower case and appear only where the language has an established name; otherwise the app shows the English name, then the Latin one. Ukrainian uses the typographic apostrophe `’` (U+2019) in tips, names and aliases.

| Term | en | tr | pl | uk |
|---|---|---|---|---|
| potting mix | mix / soil | saksı toprağı | podłoże | субстрат |
| soil (not a prepared mix) | soil | toprak | ziemia | ґрунт |
| pot | pot | saksı | doniczka | горщик |
| drainage hole | drainage hole | drenaj deliği | otwór drenażowy | дренажний отвір |
| bright indirect light | bright indirect light | parlak, dolaylı ışık | jasne, rozproszone światło | яскраве розсіяне світло |
| direct sun | direct sun | doğrudan güneş | bezpośrednie słońce | пряме сонце |
| air humidity | humidity | hava nemi | wilgotność powietrza | вологість повітря |
| cactus mix | cactus mix | kaktüs toprağı | podłoże dla kaktusów | субстрат для кактусів |
| moss pole | moss pole | yosun direği | palik z mchem | опора з моху |
| toxic to pets | toxic to pets | evcil hayvanlar için zehirli | trująca dla zwierząt domowych | токсична для домашніх тварин |
| soft water | soft water | yumuşak su | miękka woda | м’яка вода |
| root rot | root rot | kök çürümesi | zgnilizna korzeni | коренева гниль |
| temperature | 15 C | 15 °C | 15 °C | 15 °C |

## Catalog tip terms (wave 2b)

Species catalog tips for id, ja and ko use these words. Indonesian common names are lower case. Japanese and Korean names are written the way shops and plant labels write them (katakana, kanji or hangul) and appear only where the name is established; otherwise the app shows the English name, then the Latin one. Catalog search folds katakana to hiragana, so a query in either kana finds a name written in the other.

| Term | en | id | ja | ko |
|---|---|---|---|---|
| potting mix | mix | media tanam | 用土 | 배양토 |
| soil (not a prepared mix) | soil | tanah | 土 | 흙 |
| pot | pot | pot | 鉢 | 화분 |
| drainage hole | drainage hole | lubang drainase | 鉢底の穴 | 배수 구멍 |
| bright indirect light | bright indirect light | cahaya terang tidak langsung | 明るい間接光 | 밝은 간접광 |
| diffused light | diffused light | cahaya tersebar | 拡散した光 | 산란광 |
| direct sun | direct sun | matahari langsung | 直射日光 | 직사광선 |
| air humidity | humidity | kelembapan udara | 空気の湿度 | 습도 |
| moss pole | moss pole | tiang lumut | モスポール | 이끼 지주 |
| toxic | toxic | beracun | 有毒 / 毒がある | 독성이 있다 |
| soft water | soft water | air lunak | 軟水 | 연수 |
| root rot | root rot | busuk akar | 根腐れ | 뿌리가 썩다 |
| temperature | 15 C | 15 °C | 15℃ | 15°C |

## Catalog tip terms (wave 2c)

Species catalog tips for zh-Hans and hi use these words. Chinese names are the standard names used in Chinese plant books and shops (no spaces; search finds them by any part). Hindi names appear only where the name is established in everyday Hindi; otherwise the app shows the English name, then the Latin one. Hindi vowel signs are part of the word for search; the nukta is not (कॉफी finds कॉफ़ी). A popular name that botanically belongs to another plant is only an alias: ब्रह्म कमल is Saussurea obvallata, so Epiphyllum oxypetalum keeps the English name and has ब्रह्म कमल as a Hindi alias. Light labels in tips are the app labels: 弱光 / 中等光照 / 明亮散射光 / 阳光直射 and कम रोशनी / मध्यम रोशनी / तेज़ अप्रत्यक्ष रोशनी / सीधी धूप.

| Term | en | zh-Hans | hi |
|---|---|---|---|
| potting mix | mix | 栽培基质 | गमले का मिश्रण (later: मिश्रण) |
| soil (not a prepared mix) | soil | 土壤 | मिट्टी |
| pot | pot | 花盆 | गमला |
| drainage hole | drainage | 排水孔 | जल-निकासी छेद |
| bright indirect light | bright indirect light | 明亮散射光 | तेज़ अप्रत्यक्ष रोशनी |
| diffused light | diffused light | 散射光 | विसरित रोशनी |
| direct sun | direct sun | 阳光直射 | सीधी धूप |
| air humidity | humidity | 空气湿度 / 空气湿润 | हवा में नमी |
| moss pole | moss pole | 苔藓柱 | काई वाला सहारा |
| toxic | toxic | 有毒 | विषैला |
| soft water | soft water | 软水 | मृदु पानी |
| rot | rot | 腐烂 / 烂根 | सड़न / सड़ जाना |
| temperature | 15 C | 15摄氏度 | 15 डिग्री सेल्सियस |
