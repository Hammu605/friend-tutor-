package com.example.data

val ROTATING_GREETINGS = listOf(
    "Good Practice",
    "Better Practice",
    "Keep Speaking",
    "Daily Fluency",
    "Strong Progress"
)

val CEFR_LEVELS = listOf("A1", "A2", "B1", "B2", "C1", "C2")

/** Clean 2-voice catalog: 1 Female (Kore) and 1 Male (Puck). */
val AVAILABLE_VOICES = listOf(
    VoiceOption("Kore", "Female", "Warm & Clear"),
    VoiceOption("Puck", "Male", "Friendly & Natural")
)

val DEFAULT_SCENARIOS = listOf(
    TutorScenario(
        id = "free",
        title = "Free Talk",
        subtitle = "Casual daily chat",
        promptContext = "a warm, friendly conversation about daily life, hobbies, news, and ideas",
        starterMessage = "Hey! How are you feeling today? Anything fun or interesting happen lately?",
        starterMessages = listOf(
            "Hey! How are you feeling today? Anything fun or interesting happen lately?",
            "Hi friend! What kind of mood are you in right now—relaxed, busy, or curious?",
            "Good to hear from you! Tell me one thing you enjoyed eating or doing recently.",
            "Hello! If you had a completely free evening tonight, how would you spend it?",
            "Hey there! How's your week treating you so far?",
            "Hi! What's something small that made you smile today?",
            "Hey! Anything on your mind you'd love to talk about in English today?"
        )
    ),
    TutorScenario(
        id = "cafe",
        title = "Coffee Shop",
        subtitle = "Order & small talk",
        promptContext = "roleplaying as a friendly barista in a bustling Seattle coffee shop",
        starterMessage = "Good morning! Welcome in. What can I get brewing for you today?",
        starterMessages = listOf(
            "Good morning! Welcome in. What can I get brewing for you today?",
            "Hey there! Long day or just starting out? What drink sounds good right now?",
            "Hi! We just pulled a fresh batch of espresso—are you in a coffee or tea mood?",
            "Welcome to Harbor Roast! Ordering your usual, or trying something new today?",
            "Afternoon! Need something hot to warm up or iced to cool down?"
        )
    ),
    TutorScenario(
        id = "interview",
        title = "Job Interview",
        subtitle = "Career & confidence",
        promptContext = "conducting a realistic, encouraging English job interview",
        starterMessage = "Thanks for joining today. Could you tell me a little about yourself?",
        starterMessages = listOf(
            "Thanks for joining today! To start off, tell me a bit about your background.",
            "Nice to meet you! What first got you interested in this kind of work?",
            "Welcome! Before we dive in, how has your week been going?",
            "Glad you're here. What's a recent achievement you're really proud of?",
            "Good to talk with you! What kind of team environment helps you do your best work?"
        )
    ),
    TutorScenario(
        id = "travel",
        title = "Travel",
        subtitle = "Check-in & directions",
        promptContext = "roleplaying as an international airport desk agent helping a traveler",
        starterMessage = "Hello! Where are you flying to today? May I see your passport?",
        starterMessages = listOf(
            "Hello! Where are you flying to today? May I see your passport?",
            "Hi there! Traveling for work or taking a nice vacation?",
            "Welcome to the check-in desk! Are you checking any luggage today?",
            "Good day! Do you prefer a window seat or an aisle seat for this flight?",
            "Hey! First time visiting this destination, or have you been before?"
        )
    ),
    TutorScenario(
        id = "grammar",
        title = "Grammar",
        subtitle = "Precision & style",
        promptContext = "a supportive grammar coach helping the learner fix subtle errors and sound natural",
        starterMessage = "Drop any English sentence you're unsure about, and we'll polish it together.",
        starterMessages = listOf(
            "Drop any English sentence you're unsure about, and we'll polish it together.",
            "Hey! Got a tricky message, email, or phrase you want to double-check?",
            "Hi! Tell me about your day in two sentences, and I'll help make them sound native.",
            "Welcome! Which grammar rule confuses you the most—tenses, prepositions, or articles?",
            "Good to see you! Share one sentence you said recently and let's refine it."
        )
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
    // Core Confidence & Learning
    StarterVocabSeed("confident", "/ˈkɒn.fɪ.dənt/", "adjective", "Feeling sure about your own ability to do something well.", "Daily speaking makes you more confident in English."),
    StarterVocabSeed("improve", "/ɪmˈpruːv/", "verb", "To become better or make something better over time.", "Listening carefully helps improve your pronunciation."),
    StarterVocabSeed("fluent", "/ˈfluː.ənt/", "adjective", "Able to speak or write a language smoothly and easily.", "Consistent practice helps you become a fluent speaker."),
    StarterVocabSeed("practice", "/ˈpræk.tɪs/", "verb", "To do something regularly so you get better at it.", "I practice English speaking for fifteen minutes every morning."),
    StarterVocabSeed("pronunciation", "/prəˌnʌn.siˈeɪ.ʃən/", "noun", "The way a word is spoken correctly.", "Her English pronunciation is very clear and easy to follow."),
    StarterVocabSeed("curious", "/ˈkjʊə.ri.əs/", "adjective", "Eager to know or learn something new.", "Staying curious helps you pick up new words faster."),
    StarterVocabSeed("consistent", "/kənˈsɪs.tənt/", "adjective", "Doing something regularly without giving up.", "Consistent effort brings real progress every week."),
    StarterVocabSeed("patient", "/ˈpeɪ.ʃənt/", "adjective", "Able to stay calm while waiting or learning slowly.", "Be patient with yourself while learning a new language."),
    // Daily Life & Conversation
    StarterVocabSeed("convenient", "/kənˈviː.ni.ənt/", "adjective", "Easy to use or fitting well with your schedule.", "Is tomorrow morning convenient for a quick call?"),
    StarterVocabSeed("appreciate", "/əˈpriː.ʃi.eɪt/", "verb", "To be grateful for something or recognize its value.", "I really appreciate your patience while I speak."),
    StarterVocabSeed("describe", "/dɪˈskraɪb/", "verb", "To say what someone or something looks, feels, or sounds like.", "Can you describe your favorite place in three sentences?"),
    StarterVocabSeed("definitely", "/ˈdɛf.ɪ.nət.li/", "adverb", "Without any doubt; for sure.", "I will definitely join the call on Friday."),
    StarterVocabSeed("comfortable", "/ˈkʌm.fər.tə.bəl/", "adjective", "Feeling relaxed, safe, and free from worry.", "This chair is really comfortable for reading."),
    StarterVocabSeed("reliable", "/rɪˈlaɪ.ə.bəl/", "adjective", "Someone or something you can always trust and depend on.", "She is a reliable friend who always keeps her promises."),
    StarterVocabSeed("polite", "/pəˈlaɪt/", "adjective", "Showing good manners and respect to others.", "Using 'please' and 'thank you' sounds polite in English."),
    StarterVocabSeed("explain", "/ɪkˈspleɪn/", "verb", "To make an idea or situation clear and easy to understand.", "Could you explain that sentence in simpler words?"),
    StarterVocabSeed("prefer", "/prɪˈfɜːr/", "verb", "To like one thing more than another.", "I prefer warm tea over cold coffee in the morning."),
    StarterVocabSeed("recommend", "/ˌrɛk.əˈmɛnd/", "verb", "To suggest something good for someone else to try.", "Can you recommend a good restaurant nearby?"),
    StarterVocabSeed("remember", "/rɪˈmɛm.bər/", "verb", "To keep something in your mind and not forget it.", "Please remember to bring your notebook tomorrow."),
    StarterVocabSeed("decision", "/dɪˈsɪʒ.ən/", "noun", "A choice made after thinking carefully.", "Moving to a new city was a big decision."),
    // Work, Study & Interviews
    StarterVocabSeed("feedback", "/ˈfiːd.bæk/", "noun", "Helpful comments telling you what you did well or can fix.", "Thank you for the clear feedback on my spelling."),
    StarterVocabSeed("schedule", "/ˈskɛdʒ.uːl/", "noun", "A plan showing times when tasks or meetings happen.", "My study schedule includes ten minutes of dictation."),
    StarterVocabSeed("experience", "/ɪkˈspɪə.ri.əns/", "noun", "Knowledge or skill gained by doing something over time.", "I have three years of customer service experience."),
    StarterVocabSeed("opportunity", "/ˌɒp.əˈtjuː.nə.ti/", "noun", "A good chance to do or achieve something meaningful.", "This job is a great opportunity to grow my career."),
    StarterVocabSeed("responsible", "/rɪˈspɒn.sə.bəl/", "adjective", "Having a duty to take care of something or do it well.", "He is responsible for organizing the weekly meetings."),
    StarterVocabSeed("deadline", "/ˈdɛd.laɪn/", "noun", "The final time or date by which a task must be finished.", "We finished the project right before the deadline."),
    StarterVocabSeed("colleague", "/ˈkɒl.iːɡ/", "noun", "A person who works with you in the same place.", "My colleague helped me prepare for the interview."),
    StarterVocabSeed("achieve", "/əˈtʃiːv/", "verb", "To successfully reach a goal through hard work.", "You can achieve anything with steady daily focus."),
    StarterVocabSeed("solution", "/səˈluː.ʃən/", "noun", "A way to solve a problem or answer a difficult question.", "Let's work together to find the best solution."),
    StarterVocabSeed("detail", "/ˈdiː.teɪl/", "noun", "A small, individual part or fact about something.", "Please share every important detail in your email."),
    // Travel & Outings
    StarterVocabSeed("luggage", "/ˈlʌɡ.ɪdʒ/", "noun", "Bags and suitcases carried while traveling.", "I packed my luggage the night before the flight."),
    StarterVocabSeed("destination", "/ˌdɛs.tɪˈneɪ.ʃən/", "noun", "The place where someone is traveling to.", "Our final destination is just two hours away."),
    StarterVocabSeed("reservation", "/ˌrɛz.əˈveɪ.ʃən/", "noun", "A booking made in advance for a seat, table, or room.", "I have a dinner reservation under the name Singh."),
    StarterVocabSeed("directions", "/dɪˈrɛk.ʃənz/", "noun", "Instructions explaining how to get to a place.", "Excuse me, could you give me directions to the station?"),
    StarterVocabSeed("receipt", "/rɪˈsiːt/", "noun", "A printed slip showing proof that you paid for something.", "Could I please have a receipt for my purchase?"),
    StarterVocabSeed("available", "/əˈveɪ.lə.bəl/", "adjective", "Free to use, ready, or not busy.", "Are any window seats available on the morning train?"),
    // Feelings, Mindset & Useful Verbs
    StarterVocabSeed("grateful", "/ˈɡreɪt.fəl/", "adjective", "Feeling thankful for someone's help or kindness.", "I am truly grateful for your support today."),
    StarterVocabSeed("excited", "/ɪkˈsaɪ.tɪd/", "adjective", "Feeling very happy and eager about something happening soon.", "I'm excited to start my new course next week."),
    StarterVocabSeed("nervous", "/ˈnɜː.vəs/", "adjective", "Feeling slightly worried or anxious before something important.", "It's normal to feel nervous before your first interview."),
    StarterVocabSeed("encourage", "/ɪnˈkʌr.ɪdʒ/", "verb", "To give someone support, hope, or confidence.", "Good teachers always encourage students to keep trying."),
    StarterVocabSeed("consider", "/kənˈsɪd.ər/", "verb", "To think carefully about something before deciding.", "Please consider taking a short break when you feel tired."),
    StarterVocabSeed("manage", "/ˈmæn.ɪdʒ/", "verb", "To handle a task or succeed in doing something difficult.", "She manages her work and study time very well."),
    StarterVocabSeed("actually", "/ˈæk.tʃu.ə.li/", "adverb", "Used to share the true fact or politely correct something.", "Actually, I live twenty minutes from the airport."),
    StarterVocabSeed("necessary", "/ˈnɛs.ə.sər.i/", "adjective", "Needed in order to achieve something; essential.", "Daily listening is necessary to speak naturally.")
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
