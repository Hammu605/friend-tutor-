package com.example.data

val ROTATING_GREETINGS = listOf(
    "Good Practice",
    "Better Practice",
    "Keep Speaking",
    "Daily Fluency",
    "Strong Progress"
)

val CEFR_LEVELS = listOf("A1", "A2", "B1", "B2", "C1", "C2")

/** Expanded catalog of 16 Gemini prebuilt voices (8 Female + 8 Male). */
val AVAILABLE_VOICES = listOf(
    // Female (Ladies)
    VoiceOption("Kore", "Female", "Warm & Firm"),
    VoiceOption("Aoede", "Female", "Bright & Breezy"),
    VoiceOption("Leda", "Female", "Youthful & Soft"),
    VoiceOption("Callirrhoe", "Female", "Easy-going"),
    VoiceOption("Autonoe", "Female", "Clear & Cheerful"),
    VoiceOption("Despina", "Female", "Smooth & Calm"),
    VoiceOption("Erinome", "Female", "Crisp & Clear"),
    VoiceOption("Sulafat", "Female", "Warm & Friendly"),
    // Male (Gents)
    VoiceOption("Puck", "Male", "Upbeat & Friendly"),
    VoiceOption("Charon", "Male", "Calm & Deep"),
    VoiceOption("Fenrir", "Male", "Energetic & Bold"),
    VoiceOption("Orus", "Male", "Steady & Firm"),
    VoiceOption("Enceladus", "Male", "Soft & Natural"),
    VoiceOption("Iapetus", "Male", "Clear & Direct"),
    VoiceOption("Umbriel", "Male", "Relaxed & Easy"),
    VoiceOption("Algieba", "Male", "Smooth & Gentle")
)

val DEFAULT_SCENARIOS = listOf(
    TutorScenario(
        id = "free",
        title = "Free Talk",
        subtitle = "Casual daily chat",
        promptContext = "a warm, friendly conversation about daily life, hobbies, news, and ideas",
        starterMessage = "Hey there! Welcome back. What's been the highlight of your day so far?"
    ),
    TutorScenario(
        id = "cafe",
        title = "Coffee Shop",
        subtitle = "Order & small talk",
        promptContext = "roleplaying as a friendly barista in a bustling Seattle coffee shop",
        starterMessage = "Good morning! Welcome to Harbor Roast. What can I get started for you today?"
    ),
    TutorScenario(
        id = "interview",
        title = "Job Interview",
        subtitle = "Career & confidence",
        promptContext = "conducting a realistic, encouraging English job interview",
        starterMessage = "Thanks for joining today. Could you tell me a little about yourself and what excites you about this role?"
    ),
    TutorScenario(
        id = "travel",
        title = "Travel",
        subtitle = "Check-in & directions",
        promptContext = "roleplaying as an international airport desk agent helping a traveler",
        starterMessage = "Hello! May I see your passport and booking reference? Are you checking any bags today?"
    ),
    TutorScenario(
        id = "grammar",
        title = "Grammar",
        subtitle = "Precision & style",
        promptContext = "a supportive grammar coach helping the learner fix subtle errors and sound natural",
        starterMessage = "Share any English sentence you're unsure about, and I'll refine it with clear tips."
    )
)

val DEFAULT_DICTATION_PASSAGES = listOf(
    DictationPassage(
        id = "daily_morning",
        title = "Quiet Morning",
        level = "Beginner",
        lines = listOf(
            "I wake up early every morning and drink a glass of warm water.",
            "Then I open the window to enjoy the fresh air and sunlight.",
            "After breakfast, I practice speaking English for ten minutes."
        )
    ),
    DictationPassage(
        id = "market_trip",
        title = "At the Market",
        level = "Everyday",
        lines = listOf(
            "Could you please tell me how much these fresh apples cost?",
            "I would like to buy two kilograms and a small bag of rice.",
            "Thank you for your help, and have a wonderful afternoon."
        )
    ),
    DictationPassage(
        id = "job_email",
        title = "Office Message",
        level = "Intermediate",
        lines = listOf(
            "I appreciate your quick reply regarding our meeting schedule.",
            "Please let me know if Tuesday afternoon is convenient for you.",
            "I look forward to discussing the project details together."
        )
    )
)

val DEFAULT_WORD_DICTATION_SETS = listOf(
    DictationPassage(
        id = "words_5_daily",
        title = "5 Daily Words",
        level = "Easy",
        isWordList = true,
        lines = listOf("morning", "kitchen", "library", "friend", "weather")
    ),
    DictationPassage(
        id = "words_10_everyday",
        title = "10 Common Words",
        level = "Medium",
        isWordList = true,
        lines = listOf(
            "because", "through", "believe", "receipt", "schedule",
            "language", "hospital", "together", "tomorrow", "confident"
        )
    ),
    DictationPassage(
        id = "words_10_tricky",
        title = "10 Tricky Spellings",
        level = "Challenge",
        isWordList = true,
        lines = listOf(
            "necessary", "definitely", "separate", "beautiful", "experience",
            "restaurant", "opportunity", "important", "pronunciation", "comfortable"
        )
    )
)

val STARTER_VOCAB_PACK = listOf(
    StarterVocabSeed("confident", "/ˈkɒn.fɪ.dənt/", "adjective", "Feeling sure about your own ability to do something well.", "Daily speaking makes you more confident in English."),
    StarterVocabSeed("improve", "/ɪmˈpruːv/", "verb", "To become better or make something better over time.", "Listening carefully helps improve your pronunciation."),
    StarterVocabSeed("convenient", "/kənˈviː.ni.ənt/", "adjective", "Easy to use, suitable, or fitting well with your schedule.", "Is tomorrow morning convenient for a quick call?"),
    StarterVocabSeed("feedback", "/ˈfiːd.bæk/", "noun", "Helpful comments telling you what you did well or can fix.", "Thank you for the clear feedback on my spelling."),
    StarterVocabSeed("schedule", "/ˈskɛdʒ.uːl/", "noun", "A plan showing times when tasks or meetings happen.", "My study schedule includes ten minutes of dictation."),
    StarterVocabSeed("appreciate", "/əˈpriː.ʃi.eɪt/", "verb", "To be grateful for something or recognize its value.", "I really appreciate your patience while I speak."),
    StarterVocabSeed("describe", "/dɪˈskraɪb/", "verb", "To say what someone or something looks, feels, or sounds like.", "Can you describe your favorite place in three sentences?"),
    StarterVocabSeed("fluent", "/ˈfluː.ənt/", "adjective", "Able to speak or write a language smoothly and easily.", "Consistent practice helps you become a fluent speaker.")
)

val DAILY_WORDS = listOf(
    DailyWord("eloquent", "/ˈɛl.ə.kwənt/", "adjective", "Fluent, expressive, and persuasive in speaking or writing.", "She gave an eloquent toast that moved everyone at the table."),
    DailyWord("serendipity", "/ˌsɛr.ənˈdɪp.ɪ.ti/", "noun", "The occurrence of finding valuable or pleasant things by chance.", "Finding that hidden bookshop on a rainy Tuesday was pure serendipity."),
    DailyWord("resilient", "/rɪˈzɪl.jənt/", "adjective", "Able to recover quickly from difficulties or adapt well to change.", "Small daily habits help you become a more resilient speaker."),
    DailyWord("articulate", "/ɑːrˈtɪk.jʊ.lət/", "verb", "To express an idea or feeling clearly and effectively.", "Take a pause so you can articulate your main point clearly."),
    DailyWord("nuance", "/ˈnuː.ɑːns/", "noun", "A subtle difference in meaning, tone, or expression.", "Understanding nuance helps you sound natural in any conversation.")
)

val SPEAKING_PROMPTS = listOf(
    SpeakingPrompt("Morning Routine", "Daily Life", "Describe your ideal slow morning from waking up to leaving the house."),
    SpeakingPrompt("Favorite Meal", "Storytelling", "Talk about a memorable meal you shared with friends or family and why it stood out."),
    SpeakingPrompt("Explain Your Goal", "Career", "Why are you learning English right now, and how do you hope to use it next year?"),
    SpeakingPrompt("Read Aloud Drill", "Pronunciation", "Thoughtful speakers pause briefly between phrases, letting every clear consonant and rhythmic vowel land naturally.")
)
