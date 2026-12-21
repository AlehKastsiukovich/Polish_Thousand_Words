package com.polish.thousand.content

internal data class AppText(
    val back: String,
    val settings: String,
    val lessonsLabel: String,
    val wordsLearnedLabel: String,
    val languageSelectionBadge: String,
    val languageSelectionTitle: String,
    val languageSelectionDescription: String,
    val languageSelectionContinuePrefix: String,
    val languageSelectionFooter: String,
    val startLearning: String,
    val continueLearning: String,
    val settingsTitle: String,
    val settingsOverline: String,
    val supportLanguageTitle: String,
    val supportLanguageDescription: String,
    val settingsLearningSection: String,
    val settingsAccessSection: String,
    val settingsSyncSection: String,
    val settingsSyncTitle: String,
    val settingsSyncDescription: String,
    val settingsSyncSignIn: String,
    val settingsSyncLocalOnly: String,
    val settingsSyncSyncing: String,
    val settingsSyncSynced: String,
    val settingsSyncRetry: String,
    val settingsSyncSignOut: String,
    val syncErrorSignIn: String,
    val syncErrorCloud: String,
    val syncErrorUpdateRequired: String,
    val syncErrorAccountDeletion: String,
    val settingsDeleteAccount: String,
    val settingsDeleteAccountTitle: String,
    val settingsDeleteAccountMessage: String,
    val settingsDeleteAccountConfirm: String,
    val settingsLanguageSubtitle: String,
    val settingsChangeLanguage: String,
    val settingsChangesImmediately: String,
    val settingsSearchLanguage: String,
    val settingsRecommendedLanguages: String,
    val settingsAllLanguages: String,
    val settingsSelectedLanguage: String,
    val settingsProgressSaved: String,
    val settingsBackupTitle: String,
    val settingsBackupDescription: String,
    val settingsVersion: String,
    val settingsResetProgress: String,
    val settingsResetProgressDescription: String,
    val settingsResetProgressTitle: String,
    val settingsResetProgressMessage: String,
    val settingsResetProgressConfirm: String,
    val settingsResetProgressCancel: String,
    val currentPlanTitle: String,
    val premiumUnlocked: String,
    val freeStarterPlan: String,
    val premiumDescription: String,
    val freePlanDescription: String,
    val saveSettings: String,
    val keepMomentum: String,
    val later: String,
    val paywallDescription: String,
    val paywallBenefitOne: String,
    val paywallBenefitTwo: String,
    val paywallBenefitThree: String,
    val paywallSoftNote: String,
    val unlockFullCourse: String,
    val restorePurchases: String,
    val storeSetupRequired: String,
    val paymentFailed: String,
    val continueFree: String,
    val paywallFooter: String,
    val learnPhasePrefix: String,
    val practicePhasePrefix: String,
    val startPractice: String,
    val nextPhrase: String,
    val checkAnswer: String,
    val finishLesson: String,
    val nextQuestion: String,
    val chooseCorrectTranslation: String
)

internal val SupportLanguage.appText: AppText
    get() = when (this) {
        SupportLanguage.Ukrainian -> ukrainianAppText
        SupportLanguage.Russian -> russianAppText
    }

internal fun SupportLanguage.paywallTitle(completedLessons: Int): String = when (this) {
    SupportLanguage.Ukrainian ->
        "Ви вже завершили $completedLessons уроки. Цього достатньо, щоб зрозуміти, чи це вам допомагає."
    SupportLanguage.Russian ->
        "Вы уже завершили $completedLessons урока. Этого достаточно, чтобы понять, помогает ли вам приложение."
}

internal fun TopicContent.titleFor(language: SupportLanguage): String = when (id) {
    "b1_core" -> "Mów 1000"
    else -> title
}

internal fun TopicContent.descriptionFor(language: SupportLanguage): String = when (id) {
    "b1_core" -> if (language == SupportLanguage.Ukrainian) {
        "Найуживаніші польські слова й фрази для впевненого спілкування."
    } else {
        "Самые употребительные польские слова и фразы для уверенного общения."
    }
    else -> description
}

internal fun LessonContent.titleFor(language: SupportLanguage): String = when (id) {
    "core_connectors" -> if (language == SupportLanguage.Ukrainian) "Зв'язуйте думки" else "Связывайте мысли"
    "core_verbs" -> if (language == SupportLanguage.Ukrainian) "Головні дієслова" else "Главные глаголы"
    "core_actions" -> if (language == SupportLanguage.Ukrainian) "Вирішуйте справи" else "Решайте дела"
    else -> numericLessonTitle(language)
}

private fun LessonContent.numericLessonTitle(language: SupportLanguage): String {
    val start = items.firstOrNull()?.id?.substringBefore('_')?.toIntOrNull()
    val end = items.lastOrNull()?.id?.substringBefore('_')?.toIntOrNull()
    return if (start != null && end != null) {
        when (language) {
            SupportLanguage.Ukrainian -> "Слова $start-$end"
            SupportLanguage.Russian -> "Слова $start-$end"
        }
    } else {
        title
    }
}

internal fun LessonContent.descriptionFor(language: SupportLanguage): String = when (id) {
    "core_connectors" -> if (language == SupportLanguage.Ukrainian) {
        "Десять слів, з якими польська звучить чіткіше й природніше."
    } else {
        "Десять слов, с которыми польская речь звучит яснее и естественнее."
    }
    "core_verbs" -> if (language == SupportLanguage.Ukrainian) {
        "Дії, які постійно зустрічаються в розмовах, повідомленнях і сервісах."
    } else {
        "Действия, которые постоянно встречаются в разговорах, сообщениях и сервисах."
    }
    "core_actions" -> if (language == SupportLanguage.Ukrainian) {
        "Корисні дії для роботи, документів, оплат і щоденних справ."
    } else {
        "Полезные действия для работы, документов, оплат и повседневных дел."
    }
    else -> numericLessonDescription(language)
}

private fun LessonContent.numericLessonDescription(language: SupportLanguage): String =
    when (language) {
        SupportLanguage.Ukrainian -> "10 нових слів без зайвого шуму."
        SupportLanguage.Russian -> "10 новых слов без лишнего шума."
    }

private val ukrainianAppText = AppText(
    back = "Назад",
    settings = "Налаштування",
    lessonsLabel = "Уроки",
    wordsLearnedLabel = "Слова",
    languageSelectionBadge = "Оберіть мову підтримки",
    languageSelectionTitle = "Почніть тією мовою, яка для вас природна.",
    languageSelectionDescription = "Ви вивчатимете польську, але пояснення й переклади мають бути зрозумілими з першого екрана.",
    languageSelectionContinuePrefix = "Продовжити",
    languageSelectionFooter = "Мову можна змінити пізніше в налаштуваннях.",
    startLearning = "Почати навчання",
    continueLearning = "Продовжити навчання",
    settingsTitle = "Ваші параметри навчання",
    settingsOverline = "Налаштування",
    supportLanguageTitle = "Мова підтримки",
    supportLanguageDescription = "Одна мова підтримки робить уроки спокійнішими й читабельнішими.",
    settingsLearningSection = "Навчання",
    settingsAccessSection = "Доступ і дані",
    settingsSyncSection = "Дані",
    settingsSyncTitle = "Збереження в хмарі",
    settingsSyncDescription = "Увійдіть через Google, щоб повернути прогрес після очищення даних або на новому телефоні.",
    settingsSyncSignIn = "Увійти через Google",
    settingsSyncLocalOnly = "Збережено на цьому пристрої",
    settingsSyncSyncing = "Синхронізація…",
    settingsSyncSynced = "Прогрес синхронізовано",
    settingsSyncRetry = "Повторити",
    settingsSyncSignOut = "Вийти",
    syncErrorSignIn = "Не вдалося ввійти. Перевірте інтернет і спробуйте ще раз.",
    syncErrorCloud = "Не вдалося синхронізувати. Прогрес збережено на пристрої.",
    syncErrorUpdateRequired = "Оновіть застосунок, щоб синхронізувати прогрес.",
    syncErrorAccountDeletion = "Не вдалося видалити обліковий запис. Спробуйте ще раз.",
    settingsDeleteAccount = "Видалити обліковий запис",
    settingsDeleteAccountTitle = "Видалити обліковий запис?",
    settingsDeleteAccountMessage = "Обліковий запис і копію прогресу в хмарі буде видалено назавжди. Прогрес на цьому пристрої залишиться. Google попросить підтвердити вхід.",
    settingsDeleteAccountConfirm = "Видалити",
    settingsLanguageSubtitle = "Переклади та інтерфейс",
    settingsChangeLanguage = "Змінити",
    settingsChangesImmediately = "Переклади та інтерфейс зміняться одразу після вибору.",
    settingsSearchLanguage = "Знайти мову",
    settingsRecommendedLanguages = "Рекомендовані",
    settingsAllLanguages = "Усі мови",
    settingsSelectedLanguage = "Вибрано",
    settingsProgressSaved = "Збережено",
    settingsBackupTitle = "Збереження прогресу",
    settingsBackupDescription = "Android відновить прогрес після перевстановлення, якщо ввімкнено резервне копіювання Google.",
    settingsVersion = "Версія",
    settingsResetProgress = "Скинути прогрес",
    settingsResetProgressDescription = "Почати шлях заново",
    settingsResetProgressTitle = "Скинути весь прогрес?",
    settingsResetProgressMessage = "Усі вивчені слова, уроки та повторення буде видалено. Цю дію не можна скасувати.",
    settingsResetProgressConfirm = "Скинути",
    settingsResetProgressCancel = "Скасувати",
    currentPlanTitle = "Поточний план",
    premiumUnlocked = "Преміум відкрито",
    freeStarterPlan = "Безкоштовний старт",
    premiumDescription = "Ви вже відкрили повніший шлях. Рухайтеся далі у своєму темпі.",
    freePlanDescription = "Перші 100 слів безкоштовні. Далі можна один раз відкрити повний шлях до 1 000.",
    saveSettings = "Зберегти",
    keepMomentum = "Не втрачайте темп",
    later = "Пізніше",
    paywallDescription = "Відкрийте весь послідовний шлях від 100 до 1 000 найкорисніших польських слів і фраз.",
    paywallBenefitOne = "Повний шлях до 1 000 слів",
    paywallBenefitTwo = "Відмітки 250, 500, 750 і 1 000",
    paywallBenefitThree = "Одна зрозуміла послідовність без зайвих розділів",
    paywallSoftNote = "Без тиску. Можна повторювати вже відкриті слова й вирішити пізніше.",
    unlockFullCourse = "Відкрити повний курс",
    restorePurchases = "Відновити покупку",
    storeSetupRequired = "Покупки стануть доступні після налаштування App Store і Google Play.",
    paymentFailed = "Не вдалося завершити покупку. Спробуйте ще раз пізніше.",
    continueFree = "Продовжити безкоштовно",
    paywallFooter = "Не обов'язково вирішувати зараз. Безкоштовна частина й повторення залишаються доступними.",
    learnPhasePrefix = "Вивчення",
    practicePhasePrefix = "Практика",
    startPractice = "Почати практику",
    nextPhrase = "Далі",
    checkAnswer = "Перевірити",
    finishLesson = "Завершити урок",
    nextQuestion = "Наступне питання",
    chooseCorrectTranslation = "Оберіть правильний переклад"
)

private val russianAppText = AppText(
    back = "Назад",
    settings = "Настройки",
    lessonsLabel = "Уроки",
    wordsLearnedLabel = "Слова",
    languageSelectionBadge = "Выберите язык поддержки",
    languageSelectionTitle = "Начните на языке, который для вас естественен.",
    languageSelectionDescription = "Вы будете учить польский, но объяснения и переводы должны быть понятными с первого экрана.",
    languageSelectionContinuePrefix = "Продолжить",
    languageSelectionFooter = "Язык можно будет изменить позже в настройках.",
    startLearning = "Начать обучение",
    continueLearning = "Продолжить обучение",
    settingsTitle = "Ваши параметры обучения",
    settingsOverline = "Настройки",
    supportLanguageTitle = "Язык поддержки",
    supportLanguageDescription = "Один язык поддержки делает уроки спокойнее и проще для чтения.",
    settingsLearningSection = "Обучение",
    settingsAccessSection = "Доступ и данные",
    settingsSyncSection = "Данные",
    settingsSyncTitle = "Сохранение в облаке",
    settingsSyncDescription = "Войдите через Google, чтобы вернуть прогресс после очистки данных или на новом телефоне.",
    settingsSyncSignIn = "Войти через Google",
    settingsSyncLocalOnly = "Сохранено на этом устройстве",
    settingsSyncSyncing = "Синхронизация…",
    settingsSyncSynced = "Прогресс синхронизирован",
    settingsSyncRetry = "Повторить",
    settingsSyncSignOut = "Выйти",
    syncErrorSignIn = "Не удалось войти. Проверьте интернет и попробуйте ещё раз.",
    syncErrorCloud = "Не удалось синхронизировать. Прогресс сохранён на устройстве.",
    syncErrorUpdateRequired = "Обновите приложение, чтобы синхронизировать прогресс.",
    syncErrorAccountDeletion = "Не удалось удалить аккаунт. Попробуйте ещё раз.",
    settingsDeleteAccount = "Удалить аккаунт",
    settingsDeleteAccountTitle = "Удалить аккаунт?",
    settingsDeleteAccountMessage = "Аккаунт и копия прогресса в облаке будут удалены навсегда. Прогресс на этом устройстве останется. Google попросит подтвердить вход.",
    settingsDeleteAccountConfirm = "Удалить",
    settingsLanguageSubtitle = "Переводы и интерфейс",
    settingsChangeLanguage = "Изменить",
    settingsChangesImmediately = "Переводы и интерфейс изменятся сразу после выбора.",
    settingsSearchLanguage = "Найти язык",
    settingsRecommendedLanguages = "Рекомендуемые",
    settingsAllLanguages = "Все языки",
    settingsSelectedLanguage = "Выбран",
    settingsProgressSaved = "Сохранено",
    settingsBackupTitle = "Сохранение прогресса",
    settingsBackupDescription = "Android восстановит прогресс после переустановки, если включено резервное копирование Google.",
    settingsVersion = "Версия",
    settingsResetProgress = "Сбросить прогресс",
    settingsResetProgressDescription = "Начать путь заново",
    settingsResetProgressTitle = "Сбросить весь прогресс?",
    settingsResetProgressMessage = "Все изученные слова, уроки и повторения будут удалены. Это действие нельзя отменить.",
    settingsResetProgressConfirm = "Сбросить",
    settingsResetProgressCancel = "Отмена",
    currentPlanTitle = "Текущий план",
    premiumUnlocked = "Премиум открыт",
    freeStarterPlan = "Бесплатный старт",
    premiumDescription = "Вы уже открыли более полный путь. Продолжайте в своем темпе.",
    freePlanDescription = "Первые 100 слов бесплатны. Затем можно один раз открыть полный путь до 1 000.",
    saveSettings = "Сохранить",
    keepMomentum = "Не теряйте темп",
    later = "Позже",
    paywallDescription = "Откройте весь последовательный путь от 100 до 1 000 самых полезных польских слов и фраз.",
    paywallBenefitOne = "Полный путь до 1 000 слов",
    paywallBenefitTwo = "Отметки 250, 500, 750 и 1 000",
    paywallBenefitThree = "Одна понятная последовательность без лишних разделов",
    paywallSoftNote = "Без давления. Можно повторять уже открытые слова и решить позже.",
    unlockFullCourse = "Открыть полный курс",
    restorePurchases = "Восстановить покупку",
    storeSetupRequired = "Покупки станут доступны после настройки App Store и Google Play.",
    paymentFailed = "Не удалось завершить покупку. Попробуйте позже.",
    continueFree = "Продолжить бесплатно",
    paywallFooter = "Не обязательно решать сейчас. Бесплатная часть и повторения остаются доступными.",
    learnPhasePrefix = "Изучение",
    practicePhasePrefix = "Практика",
    startPractice = "Начать практику",
    nextPhrase = "Дальше",
    checkAnswer = "Проверить",
    finishLesson = "Завершить урок",
    nextQuestion = "Следующий вопрос",
    chooseCorrectTranslation = "Выберите правильный перевод"
)
