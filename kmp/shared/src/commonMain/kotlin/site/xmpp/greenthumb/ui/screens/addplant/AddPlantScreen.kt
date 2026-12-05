package site.xmpp.greenthumb.ui.screens.addplant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.platform.LocalAppLocale
import site.xmpp.greenthumb.core.platform.PickSource
import site.xmpp.greenthumb.core.platform.photoDataUri
import site.xmpp.greenthumb.core.platform.pickImage
import site.xmpp.greenthumb.core.platform.resizeJpeg
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.ui.components.GtAlertDialog
import site.xmpp.greenthumb.ui.components.GtAlertButton
import site.xmpp.greenthumb.ui.components.GtChevronDirection
import site.xmpp.greenthumb.ui.components.GtChevronMark
import site.xmpp.greenthumb.ui.components.GtDatePickerField
import site.xmpp.greenthumb.ui.components.GtImagePickerField
import site.xmpp.greenthumb.ui.components.GtImageSource
import site.xmpp.greenthumb.ui.components.GtInputField
import site.xmpp.greenthumb.ui.components.PhotoPickerHost
import site.xmpp.greenthumb.ui.components.PrimaryButton
import site.xmpp.greenthumb.ui.components.SecondaryButton
import site.xmpp.greenthumb.ui.components.gtButtonWidth
import site.xmpp.greenthumb.ui.components.formatPickerDate
import site.xmpp.greenthumb.ui.components.normalizePickerDate
import site.xmpp.greenthumb.ui.components.pickErrorText
import site.xmpp.greenthumb.ui.components.pickerToday
import site.xmpp.greenthumb.ui.components.rememberPhotoPicker
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.addPlant_addPhoto
import site.xmpp.greenthumb.ui.res.addPlant_back
import site.xmpp.greenthumb.ui.res.addPlant_adding
import site.xmpp.greenthumb.ui.res.addPlant_fertilizePlaceholder
import site.xmpp.greenthumb.ui.res.addPlant_fertilizing
import site.xmpp.greenthumb.ui.res.addPlant_lastFertilized
import site.xmpp.greenthumb.ui.res.addPlant_lastPruned
import site.xmpp.greenthumb.ui.res.addPlant_lastRepotted
import site.xmpp.greenthumb.ui.res.addPlant_lastWateredHint
import site.xmpp.greenthumb.ui.res.addPlant_lastWateredLabel
import site.xmpp.greenthumb.ui.res.addPlant_lastWateredShort
import site.xmpp.greenthumb.ui.res.addPlant_lastWateredToday
import site.xmpp.greenthumb.ui.res.addPlant_lastWateredChange
import site.xmpp.greenthumb.ui.res.addPlant_locationLabel
import site.xmpp.greenthumb.ui.res.addPlant_locationPlaceholder
import site.xmpp.greenthumb.ui.res.addPlant_nameLabel
import site.xmpp.greenthumb.ui.res.addPlant_namePlaceholder
import site.xmpp.greenthumb.ui.res.addPlant_notesLabel
import site.xmpp.greenthumb.ui.res.addPlant_notesPlaceholder
import site.xmpp.greenthumb.ui.res.addPlant_photoLabel
import site.xmpp.greenthumb.ui.res.addPlant_photoSourceTitle
import site.xmpp.greenthumb.ui.res.addPlant_pickDate
import site.xmpp.greenthumb.ui.res.addPlant_prunePlaceholder
import site.xmpp.greenthumb.ui.res.addPlant_pruning
import site.xmpp.greenthumb.ui.res.addPlant_removePhoto
import site.xmpp.greenthumb.ui.res.addPlant_sectionFertilizing
import site.xmpp.greenthumb.ui.res.addPlant_sectionPruning
import site.xmpp.greenthumb.ui.res.addPlant_sectionRepotting
import site.xmpp.greenthumb.ui.res.addPlant_repotPlaceholder
import site.xmpp.greenthumb.ui.res.addPlant_repotting
import site.xmpp.greenthumb.ui.res.addPlant_title
import site.xmpp.greenthumb.ui.res.addPlant_uploadFailed
import site.xmpp.greenthumb.ui.res.addPlant_validation_dateRequired
import site.xmpp.greenthumb.ui.res.addPlant_validation_frequencyInvalidNumber
import site.xmpp.greenthumb.ui.res.addPlant_validation_frequencyMinimum
import site.xmpp.greenthumb.ui.res.addPlant_validation_nameRequired
import site.xmpp.greenthumb.ui.res.common_camera
import site.xmpp.greenthumb.ui.res.common_cancel
import site.xmpp.greenthumb.ui.res.common_done
import site.xmpp.greenthumb.ui.res.common_gallery
import site.xmpp.greenthumb.ui.res.common_cameraPermissionDenied
import site.xmpp.greenthumb.ui.res.common_error
import site.xmpp.greenthumb.ui.res.common_galleryPermissionDenied
import site.xmpp.greenthumb.ui.res.common_permissionDeniedTitle
import site.xmpp.greenthumb.ui.res.species_change
import site.xmpp.greenthumb.ui.res.addPlant_identifyByPhoto
import site.xmpp.greenthumb.ui.res.addPlant_identifyNote
import site.xmpp.greenthumb.ui.res.addPlant_orPickSpecies
import site.xmpp.greenthumb.ui.res.addPlant_nameHint
import site.xmpp.greenthumb.ui.res.addPlant_fromSpecies
import site.xmpp.greenthumb.ui.res.addPlant_waterEvery
import site.xmpp.greenthumb.ui.res.addPlant_submit
import site.xmpp.greenthumb.ui.res.addPlant_moreOptions
import site.xmpp.greenthumb.ui.res.addPlant_moreOptionsHint
import site.xmpp.greenthumb.ui.res.addPlant_extraCare
import site.xmpp.greenthumb.ui.components.GtExpandableCard
import site.xmpp.greenthumb.ui.res.plantDetails_careWatering
import site.xmpp.greenthumb.ui.res.plantDetails_careDecrease
import site.xmpp.greenthumb.ui.res.plantDetails_careIncrease
import site.xmpp.greenthumb.ui.screens.plantdetail.CareType
import site.xmpp.greenthumb.ui.screens.plantdetail.careUnitText
import site.xmpp.greenthumb.ui.components.GtStepper
import site.xmpp.greenthumb.ui.components.gtReadableWidth
import site.xmpp.greenthumb.ui.theme.Sizes
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import site.xmpp.greenthumb.ui.res.species_clear
import site.xmpp.greenthumb.ui.res.species_prefilledHint
import site.xmpp.greenthumb.ui.res.species_title
import site.xmpp.greenthumb.ui.screens.species.IdentifyController
import site.xmpp.greenthumb.ui.screens.species.IdentifyLogic
import site.xmpp.greenthumb.ui.screens.species.IdentifyState
import site.xmpp.greenthumb.ui.screens.species.SpeciesIdentifier
import site.xmpp.greenthumb.ui.screens.species.SpeciesIdentifyDialog
import site.xmpp.greenthumb.ui.screens.species.SpeciesPickerDialog
import site.xmpp.greenthumb.ui.screens.species.rememberSpeciesCatalog
import site.xmpp.greenthumb.ui.theme.GtParagraph
import site.xmpp.greenthumb.ui.theme.GtTypography
import site.xmpp.greenthumb.ui.theme.Spacing

/**
 * Экран добавления растения (Stage 7 п.5, фича screen-add-plant) — порт
 * `app/add-plant.tsx` (549 строк, прочитана целиком).
 *
 * M11 вариант A — один короткий экран: необязательное фото, имя, степпер
 * полива (по умолчанию 7) и закреплённая внизу кнопка «Добавить».
 * «Узнать вид по фото» и заметка про Pl@ntNet появляются только при выбранном
 * фото и отправляют его только по нажатию. Свёрнутые «Ещё параметры»: место,
 * вид из списка, дата последнего полива (по умолчанию сегодня), уход
 * (удобрение/пересадка/обрезка: частота + дата) и заметки; значения живут в
 * состоянии формы и переживают сворачивание.
 *
 * Валидация — ВРУЧНУЮ по правилам insertPlantSchema ([AddPlantForm.validate])
 * без отдельной библиотеки; ошибки показываются под полями (GtTextField
 * error / подпись под пикером), submit блокируется (VAL-ADDPLANT-001).
 * Submit: валидная форма → [PlantRepository.add] (оптимистичная запись +
 * POST /api/plants; invalidate дашборда не нужен — Room сам рекомпонирует
 * список; VAL-ADDPLANT-002 — карточка появляется немедленно) → назад.
 * Нет сети — растение остаётся в журнале с меткой «не сохранено», экран
 * закрывается (VAL-APP-009). Ошибка сервера — локализованный алерт
 * (RN showAlert uploadFailed).
 *
 * Отличия от RN, осознанные по parity-файлу:
 * - react-hook-form+zod → ручная [AddPlantForm.validate] (план Stage 7 п.5);
 *   RN-хардкод русских текстов ошибок → ключи `addPlant.validation.*`;
 * - RN invalidateQueries + router.back → [PlantRepository.add] уже пишет
 *   Room; экран только возвращается назад (architecture.md §7);
 * - photoUri/photoBase64 RN-состояния → единый [AddPlantFields.photoUrl]
 *   data-URI (контракт бэкенда тот же; пикер/кроп — Stage 8 п.1);
 * - KeyboardAvoidingView → navigationBars/statusBars-пэддинги; RN-гаптика —
 *   expect-слой M10, desktop no-op;
 * - Ionicons leaf/arrow-back → Canvas-метки (material-icons в пинах нет,
 *   прецедент GtBottomTabs);
 * - RN-заголовки секций с эмодзи («🌱 Удобрение») захардкожены в
 *   RN-исходнике вне i18n; KMP берёт их из ключей `addPlant.section*`.
 *
 * Экран живёт под [AppLocalizedContent] (GtAppNavGraph). В графе форма
 * ([AddPlantFormState]) принадлежит записи навигации через [AddPlantRoute]:
 * смена языка, шрифта, темы или размера окна пересоздаёт подписи, но не
 * введённые поля, фото и черновик камеры. Репозиторий открывает opener
 * ([AccountPlantGate] — один инстанс на пользователя); экран его НЕ закрывает
 * (правило DashboardScreen: смена вкладки/темы не закрывает базу).
 */
@Composable
public fun AddPlantScreen(
    userId: String,
    opener: PlantRepositoryOpener,
    onBack: () -> Unit,
    /** Identification by photo; null hides the action (UI tests without a network seam). */
    identifier: SpeciesIdentifier? = null,
    /** Species and photo from the smart camera; the form opens prefilled with them. */
    draft: AddPlantDraft? = null,
    /** The form held by the navigation entry ([AddPlantRoute]); null keeps it in this composition only. */
    form: AddPlantFormState? = null,
) {
    val repo = remember(userId) { opener.open(userId) }
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val locale = LocalAppLocale.current

    // Состояние формы RN add-plant.tsx. Дефолт даты — todayString() (RN defaultValues).
    // «Ещё параметры» (M11 item 5) start closed on every new form, the camera draft included.
    val state = form ?: remember { AddPlantFormState.create(draft, pickerToday().toString(), locale) }
    var fields by state::fields
    var moreOpen by state::moreOpen
    var submitting by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf<AddPlantErrors?>(null) }
    var errorDialogMessage by remember { mutableStateOf<String?>(null) }
    var speciesPickerOpen by remember { mutableStateOf(false) }
    // Set by the compact date summary; the date field under «Ещё параметры» opens its picker once.
    var lastWateredPickerRequested by remember { mutableStateOf(false) }
    val lastWateredInView = remember { BringIntoViewRequester() }
    val catalog = rememberSpeciesCatalog()
    val currentCatalog by rememberUpdatedState(catalog)
    // Bytes of the cover: «Узнать вид по фото» identifies this photo, never a second pick.
    var coverBytes by state::coverBytes
    val focusManager = LocalFocusManager.current
    val identify = remember(identifier) {
        identifier?.let { seam ->
            IdentifyController(
                identifier = seam,
                pick = { source -> pickImage(source) },
                resize = { bytes -> resizeJpeg(bytes, maxSide = IdentifyLogic.PHOTO_MAX_SIDE, quality = 0.85) },
            )
        }
    }

    // The cover keeps the picked photo's aspect (long side 800), like a smart camera cover (M11c); no crop screen.
    val photoPicker = rememberPhotoPicker(keepAspect = true) { bytes ->
        coverBytes = bytes
        fields = fields.copy(photoUrl = photoDataUri(bytes))
    }

    fun identifyCover(bytes: ByteArray) {
        identify?.identifyPhoto(scope, bytes, IdentifyLogic.wireLanguage(locale)) { currentCatalog }
    }

    // Тексты — до корутин (stringResource композабелен, catch — нет).
    val uploadFailed = stringResource(Res.string.addPlant_uploadFailed)
    val cancelText = stringResource(Res.string.common_cancel)
    val photoLabel = stringResource(Res.string.addPlant_photoLabel)
    val backLabel = stringResource(Res.string.addPlant_back)
    val photoPlaceholder = stringResource(Res.string.addPlant_addPhoto)
    val photoSourceTitle = stringResource(Res.string.addPlant_photoSourceTitle)
    val removePhoto = stringResource(Res.string.addPlant_removePhoto)
    val pickDate = stringResource(Res.string.addPlant_pickDate)
    val doneText = stringResource(Res.string.common_done)
    val validation = AddPlantErrorTexts(
        nameRequired = stringResource(Res.string.addPlant_validation_nameRequired),
        frequencyInvalidNumber = stringResource(Res.string.addPlant_validation_frequencyInvalidNumber),
        frequencyMinimum = stringResource(Res.string.addPlant_validation_frequencyMinimum),
        dateRequired = stringResource(Res.string.addPlant_validation_dateRequired),
    )

    fun submit() {
        val current = AddPlantForm.validate(fields, validation)
        errors = current
        if (AddPlantForm.opensMoreOptions(current)) moreOpen = true
        if (!current.canSubmit || submitting) return
        submitting = true
        scope.launch {
            try {
                // Saved or queued offline: the dashboard already shows the plant.
                repo.addOrQueue(AddPlantForm.toInsertPlantDto(fields))
                onBack()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                // RN showAlert(t('addPlant.uploadFailed'), err?.message).
                errorDialogMessage = error.message ?: error.toString()
            } finally {
                submitting = false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("addPlant_form")
                    .verticalScroll(rememberScrollState())
                    .gtReadableWidth()
                    .padding(start = Spacing.xl, end = Spacing.xl, top = Spacing.xl, bottom = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                // Шапка: назад + заголовок (RN header row).
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
                ) {
                    Box(
                        modifier = Modifier
                            .size(Sizes.touch)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                            ) { onBack() }
                            .semantics { contentDescription = backLabel },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        GtChevronMark(
                            tint = scheme.onSurface,
                            modifier = Modifier.size(Spacing.xl),
                            direction = GtChevronDirection.Left,
                        )
                    }
                    Text(
                        text = stringResource(Res.string.addPlant_title),
                        style = GtTypography.screenTitle,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }

                // Optional photo box: a chosen photo only becomes the cover (M10 item 9b).
                val hasPhoto = fields.photoUrl.isNotEmpty()
                GtImagePickerField(
                    modifier = Modifier.fillMaxWidth(),
                    height = if (hasPhoto) Sizes.photoBoxTall else Sizes.photoBoxShort,
                    sheetTagPrefix = "addPlant_photo",
                    hasImage = hasPhoto,
                    label = if (hasPhoto) photoLabel else photoPlaceholder,
                    sourceTitle = photoSourceTitle,
                    cameraLabel = stringResource(Res.string.common_camera),
                    galleryLabel = stringResource(Res.string.common_gallery),
                    removeLabel = removePhoto,
                    cancelLabel = cancelText,
                    photoUrl = fields.photoUrl,
                    onPickRequested = { source ->
                        photoPicker.launch(
                            scope,
                            when (source) {
                                GtImageSource.Camera -> PickSource.Camera
                                GtImageSource.Gallery -> PickSource.Gallery
                            },
                        )
                    },
                    onRemove = {
                        coverBytes = null
                        fields = fields.copy(photoUrl = "")
                    },
                )

                // Recognition is offered only for a chosen photo and runs only on this tap (M11 item 5).
                val cover = coverBytes
                if (identify != null && cover != null && AddPlantForm.canIdentify(fields, hasCover = true)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        SecondaryButton(
                            text = stringResource(Res.string.addPlant_identifyByPhoto),
                            onClick = {
                                focusManager.clearFocus()
                                identifyCover(cover)
                            },
                            modifier = Modifier.gtButtonWidth().testTag("addPlant_identify"),
                        )
                        Text(
                            text = stringResource(Res.string.addPlant_identifyNote),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // Name: always an ordinary field; a species name is marked «по виду» until edited.
                LabeledField(
                    label = stringResource(Res.string.addPlant_nameLabel),
                    mark = if (AddPlantForm.nameFromSpecies(fields)) "addPlant_nameFromSpecies" else null,
                ) {
                    GtInputField(
                        value = fields.name,
                        onValueChange = { fields = fields.copy(name = it) },
                        placeholder = stringResource(Res.string.addPlant_namePlaceholder),
                        error = errors?.name,
                    )
                    if (fields.speciesId != null || fields.speciesName != null) {
                        Text(
                            text = stringResource(Res.string.addPlant_nameHint),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.testTag("addPlant_nameHint"),
                        )
                    }
                }

                LabeledField(
                    label = stringResource(Res.string.addPlant_waterEvery),
                    mark = if (AddPlantForm.waterFromSpecies(fields)) "addPlant_waterFromSpecies" else null,
                ) {
                    val water = AddPlantForm.waterValue(fields)
                    val waterTitle = stringResource(Res.string.plantDetails_careWatering)
                    GtStepper(
                        value = water,
                        range = AddPlantForm.WATER_RANGE,
                        onValueChange = { fields = AddPlantForm.withWater(fields, it) },
                        unit = careUnitText(CareType.Water, water),
                        decreaseLabel = stringResource(Res.string.plantDetails_careDecrease, waterTitle),
                        increaseLabel = stringResource(Res.string.plantDetails_careIncrease, waterTitle),
                        testTagPrefix = "addPlant_water",
                    )
                }

                LastWateredSummary(
                    value = fields.lastWateredDate,
                    locale = locale,
                    placeholder = pickDate,
                    onClick = {
                        focusManager.clearFocus()
                        moreOpen = true
                        lastWateredPickerRequested = true
                    },
                )

                GtExpandableCard(
                    title = stringResource(Res.string.addPlant_moreOptions),
                    hint = stringResource(Res.string.addPlant_moreOptionsHint),
                    expanded = moreOpen,
                    onToggle = {
                        focusManager.clearFocus()
                        moreOpen = !moreOpen
                    },
                    headerTag = "addPlant_more",
                ) {
                    LabeledField(label = stringResource(Res.string.addPlant_locationLabel)) {
                        GtInputField(
                            value = fields.location,
                            onValueChange = { fields = fields.copy(location = it) },
                            placeholder = stringResource(Res.string.addPlant_locationPlaceholder),
                            modifier = Modifier.testTag("addPlant_location"),
                        )
                    }

                    SpeciesField(
                        fields = fields,
                        chosenName = catalog?.byId(fields.speciesId)?.nameFor(locale),
                        onPick = {
                            focusManager.clearFocus()
                            speciesPickerOpen = true
                        },
                        onClear = { fields = AddPlantForm.clearSpecies(fields) },
                    )

                    Column(
                        modifier = Modifier
                            .testTag("addPlant_lastWatered")
                            .bringIntoViewRequester(lastWateredInView),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        FormLabel(text = stringResource(Res.string.addPlant_lastWateredLabel))
                        Text(
                            text = stringResource(Res.string.addPlant_lastWateredHint),
                            style = GtParagraph.of(MaterialTheme.typography.bodySmall),
                            color = scheme.onSurfaceVariant,
                        )
                        GtDatePickerField(
                            value = fields.lastWateredDate,
                            onValueChange = { date -> fields = fields.copy(lastWateredDate = date) },
                            placeholder = pickDate,
                            confirmLabel = doneText,
                            dismissLabel = cancelText,
                            languageTag = locale,
                            errorText = errors?.lastWateredDate,
                            openRequested = lastWateredPickerRequested,
                            onOpenRequestHandled = {
                                lastWateredPickerRequested = false
                                scope.launch { lastWateredInView.bringIntoView() }
                            },
                            fieldTestTag = "addPlant_lastWateredField",
                        )
                    }

                    Text(
                        text = stringResource(Res.string.addPlant_extraCare),
                        style = GtTypography.sectionTitle,
                        color = scheme.onSurface,
                    )
                    CareSubSection(title = stringResource(Res.string.addPlant_sectionFertilizing)) {
                        FrequencyField(
                            value = fields.fertilizeFrequencyText,
                            onValueChange = { fields = fields.copy(fertilizeFrequencyText = it) },
                            label = stringResource(Res.string.addPlant_fertilizing),
                            placeholder = stringResource(Res.string.addPlant_fertilizePlaceholder),
                            tag = "addPlant_fertilize",
                        )
                        DateField(
                            value = fields.lastFertilizedDate,
                            onValueChange = { fields = fields.copy(lastFertilizedDate = it) },
                            label = stringResource(Res.string.addPlant_lastFertilized),
                            locale = locale,
                            placeholder = pickDate,
                            confirmLabel = doneText,
                            dismissLabel = cancelText,
                        )
                    }
                    CareSubSection(title = stringResource(Res.string.addPlant_sectionRepotting)) {
                        FrequencyField(
                            value = fields.repotFrequencyText,
                            onValueChange = { fields = fields.copy(repotFrequencyText = it) },
                            label = stringResource(Res.string.addPlant_repotting),
                            placeholder = stringResource(Res.string.addPlant_repotPlaceholder),
                            tag = "addPlant_repot",
                        )
                        DateField(
                            value = fields.lastRepottedDate,
                            onValueChange = { fields = fields.copy(lastRepottedDate = it) },
                            label = stringResource(Res.string.addPlant_lastRepotted),
                            locale = locale,
                            placeholder = pickDate,
                            confirmLabel = doneText,
                            dismissLabel = cancelText,
                        )
                    }
                    CareSubSection(title = stringResource(Res.string.addPlant_sectionPruning)) {
                        FrequencyField(
                            value = fields.pruneFrequencyText,
                            onValueChange = { fields = fields.copy(pruneFrequencyText = it) },
                            label = stringResource(Res.string.addPlant_pruning),
                            placeholder = stringResource(Res.string.addPlant_prunePlaceholder),
                            tag = "addPlant_prune",
                        )
                        DateField(
                            value = fields.lastPrunedDate,
                            onValueChange = { fields = fields.copy(lastPrunedDate = it) },
                            label = stringResource(Res.string.addPlant_lastPruned),
                            locale = locale,
                            placeholder = pickDate,
                            confirmLabel = doneText,
                            dismissLabel = cancelText,
                        )
                    }

                    LabeledField(label = stringResource(Res.string.addPlant_notesLabel)) {
                        GtInputField(
                            value = fields.notes,
                            onValueChange = { fields = fields.copy(notes = it) },
                            placeholder = stringResource(Res.string.addPlant_notesPlaceholder),
                            singleLine = false,
                            modifier = Modifier.testTag("addPlant_notes"),
                        )
                    }
                }
            }

            // «Добавить» stays pinned under the scrolling form (M11 item 5).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(scheme.background)
                    .gtReadableWidth()
                    .padding(horizontal = Spacing.xl, vertical = Spacing.sm),
            ) {
                PrimaryButton(
                    text = if (submitting) stringResource(Res.string.addPlant_adding) else stringResource(Res.string.addPlant_submit),
                    onClick = { submit() },
                    enabled = !submitting,
                    modifier = Modifier.gtButtonWidth().heightIn(min = Sizes.touch).testTag("addPlant_submit"),
                )
            }
        }
        // Пикер фото поверх экрана (Stage 8 п.1): файловый диалог (jvm),
        // кроп-экран, алерты разрешения/ошибки.
        PhotoPickerHost(photoPicker)
    }

    if (speciesPickerOpen) {
        SpeciesPickerDialog(
            catalog = catalog,
            language = locale,
            onPick = { entry ->
                speciesPickerOpen = false
                focusManager.clearFocus()
                fields = AddPlantForm.applySpecies(fields, entry, locale)
                moreOpen = true
            },
            onDismiss = {
                speciesPickerOpen = false
                focusManager.clearFocus()
            },
        )
    }

    if (identify != null && identify.state != IdentifyState.Idle) {
        SpeciesIdentifyDialog(
            state = identify.state,
            language = locale,
            onPick = { candidate ->
                identify.dismiss()
                focusManager.clearFocus()
                fields = AddPlantForm.applyCandidate(fields, candidate, locale)
                // The species and its care intervals live under «Ещё параметры»; show them.
                moreOpen = true
            },
            onSearchCatalog = {
                identify.dismiss()
                speciesPickerOpen = true
            },
            onDismiss = {
                identify.dismiss()
                focusManager.clearFocus()
            },
        )
    }

    identify?.deniedSource?.let { source ->
        GtAlertDialog(
            title = stringResource(Res.string.common_permissionDeniedTitle),
            message = stringResource(
                when (source) {
                    PickSource.Camera -> Res.string.common_cameraPermissionDenied
                    PickSource.Gallery -> Res.string.common_galleryPermissionDenied
                },
            ),
            onDismissRequest = identify::dismissDenied,
        )
    }

    identify?.pickErrorMessage?.let { message ->
        GtAlertDialog(
            title = stringResource(Res.string.common_error),
            message = pickErrorText(message),
            onDismissRequest = identify::dismissPickError,
        )
    }

    // Ошибка загрузки (RN showAlert(t('addPlant.uploadFailed'), err.message)).
    val dialogMessage = errorDialogMessage
    if (dialogMessage != null) {
        GtAlertDialog(
            title = uploadFailed,
            message = dialogMessage,
            buttons = listOf(GtAlertButton(text = "OK")),
            onDismissRequest = { errorDialogMessage = null },
        )
    }
}

/** The species under «Ещё параметры»: the list entry, or the chosen species with change and clear. */
@Composable
private fun SpeciesField(fields: AddPlantFields, chosenName: String?, onPick: () -> Unit, onClear: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    if (fields.speciesId == null && fields.speciesName == null) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextAction(
                text = stringResource(Res.string.addPlant_orPickSpecies),
                color = scheme.tertiary,
                modifier = Modifier.testTag("addPlant_pickSpecies"),
                onClick = onPick,
            )
        }
        return
    }
    LabeledField(label = stringResource(Res.string.species_title)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                Text(
                    text = chosenName ?: fields.speciesName.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                )
                if (chosenName != null) {
                    Text(
                        text = fields.speciesName.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            TextAction(text = stringResource(Res.string.species_change), color = scheme.tertiary, onClick = onPick)
            TextAction(text = stringResource(Res.string.species_clear), color = scheme.error, onClick = onClear)
        }
        if (chosenName != null) {
            Text(
                text = stringResource(Res.string.species_prefilledHint),
                // A two-line hint, not a paragraph: justified, its short lines got wide gaps (tr).
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The compact form's last-watered line: the date the form will save (today by default) and «Изменить».
 * The whole row is one control; it opens the full date field's picker under «Ещё параметры».
 */
@Composable
private fun LastWateredSummary(value: String?, locale: String, placeholder: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val date = normalizePickerDate(value)
    val shown = when {
        date == null -> placeholder
        date == pickerToday().toString() -> stringResource(Res.string.addPlant_lastWateredToday, formatPickerDate(date, locale))
        else -> formatPickerDate(date, locale)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("addPlant_lastWateredSummary")
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = Sizes.touch)
            .padding(vertical = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            FormLabel(text = stringResource(Res.string.addPlant_lastWateredShort))
            Text(text = shown, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
        }
        Text(
            text = stringResource(Res.string.addPlant_lastWateredChange),
            style = MaterialTheme.typography.labelLarge,
            color = scheme.tertiary,
        )
    }
}

/** Small text button inside a row; at least [Sizes.touch] in both directions. */
@Composable
private fun TextAction(text: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .sizeIn(minWidth = Sizes.touch, minHeight = Sizes.touch)
            .padding(horizontal = Spacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = color, textAlign = TextAlign.Center)
    }
}
/**
 * Подпись и поле одной группой: зазор [Spacing.xs] (RN marginBottom 6), без резерва под пустую подпись.
 * A non-null [mark] (its test tag) shows «по виду» at the end of the label row.
 */
@Composable
private fun LabeledField(label: String, mark: String? = null, field: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) { FormLabel(text = label) }
            if (mark != null) {
                Text(
                    text = stringResource(Res.string.addPlant_fromSpecies),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.testTag(mark),
                )
            }
        }
        field()
    }
}

/** Подпись поля формы (RN labelStyle: 12/600 uppercase mutedForeground). */
@Composable
private fun FormLabel(text: String) {
    Text(
        text = text,
        style = GtTypography.fieldLabel,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Карточка подраздела расширенного ухода (RN CareSubSection). */
@Composable
private fun CareSubSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(
            text = title,
            style = GtTypography.sectionTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        content()
    }
}

/** Поле частоты продвинутого ухода (число, RN keyboardType numeric). */
@Composable
private fun FrequencyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    tag: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        GtInputField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            modifier = Modifier.testTag(tag),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
}

/** Дата продвинутого ухода: подпись + пикер (без обязательности). */
@Composable
private fun DateField(
    value: String?,
    onValueChange: (String) -> Unit,
    label: String,
    locale: String,
    placeholder: String,
    confirmLabel: String,
    dismissLabel: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        GtDatePickerField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            confirmLabel = confirmLabel,
            dismissLabel = dismissLabel,
            languageTag = locale,
        )
    }
}
