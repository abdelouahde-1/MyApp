package com.teacher.gradebook.data

/** What a lesson practises, from the tag in the book's table of contents ("GRAMMAR 2" → GRAMMAR). */
enum class Kind { INTRODUCTION, VOCABULARY, LISTENING, SPEAKING, FUNCTION, GRAMMAR, READING, WRITING, SONG, TEST }

data class Lesson(val id: String, val tag: String, val title: String, val page: Int) {
    val kind: Kind = when {
        tag.startsWith("Test") || tag.startsWith("End of Term") -> Kind.TEST
        else -> Kind.valueOf(tag.substringBefore(' ').uppercase())
    }
}

data class PlanUnit(val number: Int, val title: String, val page: Int, val lessons: List<Lesson>)

data class Plan(val id: String, val level: String, val units: List<PlanUnit>) {
    val lessons get() = units.flatMap { it.lessons }
    fun unitOf(lessonId: String) = units.first { u -> u.lessons.any { it.id == lessonId } }
}

private class PlanBuilder(private val id: String) {
    val units = mutableListOf<PlanUnit>()
    fun unit(number: Int, title: String, page: Int, lessons: UnitBuilder.() -> Unit) {
        val b = UnitBuilder("$id-u$number").apply(lessons)
        units += PlanUnit(number, title, page, b.lessons)
    }
}

private class UnitBuilder(private val prefix: String) {
    val lessons = mutableListOf<Lesson>()
    /** One line of the table of contents: page, tag, title. */
    fun l(page: Int, tag: String, title: String) { lessons += Lesson("$prefix-l${lessons.size + 1}", tag, title, page) }
}

private fun plan(id: String, level: String, build: PlanBuilder.() -> Unit) = Plan(id, level, PlanBuilder(id).apply(build).units)

object Plans {
    /** 1st year Baccalaureate (the yellow book). */
    val bac1 = plan("bac1", "1st Bac") {
        unit(1, "Education", 1) {
            l(1, "INTRODUCTION", "At School")
            l(2, "LISTENING", "Re-think education!")
            l(3, "VOCABULARY", "School activities")
            l(4, "FUNCTION", "Express Yourself!")
            l(5, "READING", "Educating Girls")
            l(6, "GRAMMAR", "Past Simple (Regular verbs)")
            l(7, "GRAMMAR", "Past Simple (Irregular verbs)")
            l(8, "WRITING", "A Paragraph")
            l(9, "Test N°1 Preparation", "Language & Writing")
        }
        unit(2, "Social Problems", 10) {
            l(10, "INTRODUCTION", "Social problems!")
            l(11, "LISTENING", "Drugs & Divorce")
            l(12, "FUNCTION", "Complaining!")
            l(13, "READING", "A Home for the Homeless")
            l(14, "GRAMMAR", "Used to")
            l(15, "SONG", "Another Day in Paradise")
            l(16, "GRAMMAR", "The Articles")
            l(17, "WRITING", "A Paragraph")
            l(18, "Test N°2 Preparation", "Reading & Language")
        }
        unit(3, "Health and Welfare", 20) {
            l(20, "INTRODUCTION", "Healthy & Unhealthy Habits!")
            l(21, "LISTENING", "A Healthy Lifestyle")
            l(22, "VOCABULARY", "Health Problems")
            l(23, "FUNCTION", "Ask for & Seek Advice")
            l(24, "GRAMMAR", "Modals")
            l(25, "READING", "Obesity")
            l(26, "GRAMMAR", "Present Perfect Simple")
            l(27, "WRITING", "Formal Letter")
            l(28, "Test N°3 Preparation", "Language & Writing")
        }
        unit(4, "Environment and Ecology", 29) {
            l(29, "INTRODUCTION", "Ecological problems")
            l(30, "VOCABULARY", "Ecological Solutions")
            l(31, "LISTENING", "Climate Change!")
            l(32, "FUNCTION", "Making a Suggestion")
            l(33, "GRAMMAR", "Time & Place prepositions")
            l(34, "READING", "Protect The Planet!")
            l(35, "GRAMMAR", "Too & Enough")
            l(36, "WRITING", "Punctuation & Capitalization")
            l(37, "WRITING", "You Need a Topic Sentence!")
            l(38, "Test N°4 Preparation", "Global test")
        }
        unit(5, "Entertainment", 40) {
            l(40, "VOCABULARY", "Free time activities")
            l(41, "LISTENING", "My Favourite Hobbies")
            l(42, "SPEAKING", "I Love Skating in The Park")
            l(43, "FUNCTION", "Express Interest & Indifference")
            l(44, "READING", "Too Much Free-Time!")
            l(45, "GRAMMAR", "Past Continuous")
            l(46, "WRITING", "Film Review")
        }
        unit(6, "Mass Media", 48) {
            l(48, "INTRODUCTION", "My Favourite Mass Media!")
            l(49, "VOCABULARY", "Forms of Mass Media")
            l(50, "LISTENING", "Reporters In Danger Zones!")
            l(51, "FUNCTION", "Feelings & Emotions")
            l(52, "READING", "Pros and Cons of Mass Media")
            l(53, "GRAMMAR", "Passive Voice")
            l(54, "WRITING", "Informal Email")
        }
        unit(7, "Celebrations", 55) {
            l(55, "VOCABULARY", "Types of celebrations")
            l(56, "READING", "Christmas!")
            l(58, "LISTENING", "Las Fallas Festival")
            l(59, "FUNCTION", "Apologizing")
            l(60, "GRAMMAR", "Relative Pronouns")
            l(61, "WRITING", "Personal Letter")
        }
        unit(8, "Our Cultural Heritage", 62) {
            l(62, "VOCABULARY", "Cultural Aspects")
            l(63, "LISTENING", "Cultures Around the World")
            l(64, "READING", "Cultural Diversity")
            l(65, "FUNCTION", "Possibility & Impossibility")
            l(66, "GRAMMAR", "Phrasal Verbs")
            l(67, "GRAMMAR", "Conditional Zero")
            l(68, "GRAMMAR", "Conditional One")
            l(69, "WRITING", "Biography")
        }
        unit(9, "Human Rights", 70) {
            l(70, "VOCABULARY", "Human Rights")
            l(71, "READING", "I Have a Dream!")
            l(72, "FUNCTION", "Wish & Hope")
            l(73, "GRAMMAR", "Conditional 2")
            l(74, "LISTENING", "We Are The World")
            l(75, "GRAMMAR", "Reported Speech")
            l(77, "WRITING", "Formal Letter")
        }
        unit(10, "Travel & Holiday", 78) {
            l(78, "VOCABULARY", "Exploring the World")
            l(79, "LISTENING", "Dream Holidays")
            l(80, "FUNCTION", "Asking for & Giving Promises")
            l(81, "READING", "A Tale of Two Holidays")
            l(82, "WRITING", "Informal Letter")
        }
    }

    /** 2nd year Baccalaureate (the blue book). */
    val bac2 = plan("bac2", "2nd Bac") {
        unit(1, "The Gifts of Youth", 1) {
            l(1, "VOCABULARY 1", "The Qualities of Youth")
            l(3, "VOCABULARY 2", "Generation Gap!")
            l(4, "LISTENING", "Young Adults in Parents' House")
            l(5, "FUNCTION", "Make and Respond to Requests")
            l(6, "GRAMMAR 1", "Gerund & Infinitive")
            l(7, "GRAMMAR 2", "Gerund & Infinitive")
            l(8, "READING", "A Young Moroccan Adventurer")
            l(10, "WRITING", "A Descriptive Paragraph")
            l(11, "Test N°1 Preparation", "Language (unit 1)")
        }
        unit(2, "Humor", 12) {
            l(12, "VOCABULARY", "Sources of Humor")
            l(13, "LISTENING", "Humor & Jokes")
            l(15, "FUNCTION", "Asking for Clarification")
            l(16, "GRAMMAR 1", "Present Modals")
            l(17, "GRAMMAR 2", "Past Modals")
            l(18, "READING", "Making People Laugh")
            l(20, "WRITING", "A Funny Story")
            l(21, "Test N°2 Preparation", "Language & Writing (units 1-2)")
        }
        unit(3, "Types of Education", 22) {
            l(22, "VOCABULARY 1", "Types of Education")
            l(23, "VOCABULARY 2", "Literacy Vs. Illiteracy")
            l(24, "LISTENING", "Re-think Education")
            l(25, "FUNCTION", "Express Purpose")
            l(26, "GRAMMAR", "Past Perfect Simple")
            l(27, "READING", "A Second Chance Through Literacy")
            l(29, "WRITING", "A Report")
            l(30, "Test N°3 Preparation", "Reading & Language (units 1-3)")
        }
        unit(4, "Sustainable Development", 31) {
            l(31, "VOCABULARY", "Problems & Solutions")
            l(32, "LISTENING", "How to Sustain the Development?")
            l(33, "FUNCTION", "Cause & Effect")
            l(34, "GRAMMAR", "Future Perfect")
            l(35, "READING", "The Goals of Sustainable Development")
            l(36, "WRITING", "A Formal Letter")
            l(37, "Test N°4 Preparation", "Global Test (units 1-4)")
        }
        unit(5, "Women and Power", 39) {
            l(39, "VOCABULARY 1", "Obstacles & Factors")
            l(40, "VOCABULARY 2", "Obstacles & Factors")
            l(41, "LISTENING", "The Role of Women in Society")
            l(42, "FUNCTION 1", "Linking Words of Addition")
            l(43, "FUNCTION 2", "Linking Words of Concession")
            l(44, "GRAMMAR", "Passive Forms")
            l(45, "READING", "Inspiring Women from Morocco")
            l(47, "WRITING", "Book/Film Review")
            l(48, "End of Term Checking", "Global Exam (units 1-5)")
        }
        unit(6, "Cultural Values", 50) {
            l(50, "VOCABULARY", "The Values of Our Culture")
            l(51, "LISTENING", "Culture Shock")
            l(52, "FUNCTION", "Complaining and Apologizing")
            l(53, "READING", "Mixed Marriages")
            l(54, "GRAMMAR", "Phrasal Verbs")
            l(56, "WRITING", "Informal Letter")
            l(57, "Test N°5 Preparation", "Language (units 1-6)")
        }
        unit(7, "Citizenship", 58) {
            l(58, "VOCABULARY", "Active Citizenship")
            l(59, "LISTENING", "Global Citizenship")
            l(60, "FUNCTION", "Ask for & Give Advice")
            l(61, "READING", "Active Citizenship")
            l(62, "GRAMMAR", "Reporting Statements")
            l(63, "GRAMMAR", "Reporting Commands, Requests & Advice")
            l(64, "GRAMMAR", "Reporting Modals, Time & Place Indicators")
            l(65, "WRITING", "A School Magazine Article")
            l(66, "Test N°6 Preparation", "Language & Reading (units 1-7)")
        }
        unit(8, "International Organizations", 68) {
            l(68, "VOCABULARY", "International Organizations")
            l(70, "LISTENING", "The United Nations (UN)")
            l(71, "FUNCTION", "Responding to News")
            l(72, "READING", "A Global Effort for a Better World")
            l(73, "FUNCTION", "Linking Words (Review & Practice)")
            l(74, "WRITING", "Formal E-mail")
            l(75, "Test N°7 Preparation", "Language & Writing (units 1-8)")
        }
        unit(9, "Science & Technology", 76) {
            l(76, "VOCABULARY", "Science & Technology")
            l(77, "LISTENING", "Technology Today")
            l(78, "FUNCTION", "Certainty & Uncertainty")
            l(79, "GRAMMAR", "Making a Wish")
            l(80, "GRAMMAR", "Conditional Type 3")
            l(81, "READING", "Sophia The Robot")
            l(83, "WRITING", "Informal E-mail")
            l(84, "Test N°8 Preparation", "Global Test (units 1-9)")
        }
        unit(10, "Brain Drain", 86) {
            l(86, "VOCABULARY", "Loss of Human Capital")
            l(87, "FUNCTION", "Expressing Regret")
            l(88, "GRAMMAR", "Relative Pronouns")
            l(89, "READING", "The Migration of Talent")
            l(90, "WRITING", "Argumentative Essay")
        }
    }

    val all = listOf(bac1, bac2)
    fun byId(id: String) = all.firstOrNull { it.id == id } ?: bac2
}
