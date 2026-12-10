package app.esc.hell.domain

/**
 * Qur'an verses and short remembrances (dhikr) shown while "Islamic reminders" is on.
 *
 * The Arabic is the Uthmani text and the English is Saheeh International, generated verbatim
 * from api.alquran.cloud (editions quran-uthmani and en.sahih). Never retype or edit them by hand:
 * one wrong mark changes the Qur'an. A partial verse is one whole clause, cut at the verse's own
 * pause mark, and its reference names the verse it comes from.
 */
data class Verse(
    val arabic: String,
    val english: String,
    val surah: String,
    /** "surah:ayah" or "surah:first-last". */
    val ref: String
) {
    /** For example "Az-Zumar 39:53". */
    val citation: String get() = "$surah $ref"
}

/** A remembrance to repeat [target] times, with its meaning. */
data class Dhikr(val arabic: String, val english: String, val target: Int = 33)

object Faith {
    const val BISMILLAH = "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ"

    /** For the moment an urge hits. */
    val URGE: List<Verse> = listOf(
        Verse("إِنَّ ٱلَّذِينَ ٱتَّقَوْا۟ إِذَا مَسَّهُمْ طَٰٓئِفٌۭ مِّنَ ٱلشَّيْطَٰنِ تَذَكَّرُوا۟ فَإِذَا هُم مُّبْصِرُونَ ﴿٢٠١﴾", "Indeed, those who fear Allah - when an impulse touches them from Satan, they remember [Him] and at once they have insight.", "Al-A'raaf", "7:201"),
        Verse("وَأَمَّا مَنْ خَافَ مَقَامَ رَبِّهِۦ وَنَهَى ٱلنَّفْسَ عَنِ ٱلْهَوَىٰ ﴿٤٠﴾ فَإِنَّ ٱلْجَنَّةَ هِىَ ٱلْمَأْوَىٰ ﴿٤١﴾", "But as for he who feared the position of his Lord and prevented the soul from [unlawful] inclination, Then indeed, Paradise will be [his] refuge.", "An-Naazi'aat", "79:40-41"),
        Verse("ٱلَّذِينَ ءَامَنُوا۟ وَتَطْمَئِنُّ قُلُوبُهُم بِذِكْرِ ٱللَّهِ ۗ أَلَا بِذِكْرِ ٱللَّهِ تَطْمَئِنُّ ٱلْقُلُوبُ ﴿٢٨﴾", "Those who have believed and whose hearts are assured by the remembrance of Allah. Unquestionably, by the remembrance of Allah hearts are assured.", "Ar-Ra'd", "13:28"),
        Verse("يَٰٓأَيُّهَا ٱلَّذِينَ ءَامَنُوا۟ ٱسْتَعِينُوا۟ بِٱلصَّبْرِ وَٱلصَّلَوٰةِ ۚ إِنَّ ٱللَّهَ مَعَ ٱلصَّٰبِرِينَ ﴿١٥٣﴾", "O you who have believed, seek help through patience and prayer. Indeed, Allah is with the patient.", "Al-Baqara", "2:153"),
        Verse("وَلَقَدْ خَلَقْنَا ٱلْإِنسَٰنَ وَنَعْلَمُ مَا تُوَسْوِسُ بِهِۦ نَفْسُهُۥ ۖ وَنَحْنُ أَقْرَبُ إِلَيْهِ مِنْ حَبْلِ ٱلْوَرِيدِ ﴿١٦﴾", "And We have already created man and know what his soul whispers to him, and We are closer to him than [his] jugular vein", "Qaaf", "50:16"),
        Verse("وَمَآ أُبَرِّئُ نَفْسِىٓ ۚ إِنَّ ٱلنَّفْسَ لَأَمَّارَةٌۢ بِٱلسُّوٓءِ إِلَّا مَا رَحِمَ رَبِّىٓ ۚ إِنَّ رَبِّى غَفُورٌۭ رَّحِيمٌۭ ﴿٥٣﴾", "And I do not acquit myself. Indeed, the soul is a persistent enjoiner of evil, except those upon which my Lord has mercy. Indeed, my Lord is Forgiving and Merciful.", "Yusuf", "12:53"),
        Verse("وَٱلَّذِينَ جَٰهَدُوا۟ فِينَا لَنَهْدِيَنَّهُمْ سُبُلَنَا ۚ وَإِنَّ ٱللَّهَ لَمَعَ ٱلْمُحْسِنِينَ ﴿٦٩﴾", "And those who strive for Us - We will surely guide them to Our ways. And indeed, Allah is with the doers of good.", "Al-Ankaboot", "29:69")
    )

    /** After a slip: mercy and turning back. */
    val SLIP: List<Verse> = listOf(
        Verse("قُلْ يَٰعِبَادِىَ ٱلَّذِينَ أَسْرَفُوا۟ عَلَىٰٓ أَنفُسِهِمْ لَا تَقْنَطُوا۟ مِن رَّحْمَةِ ٱللَّهِ ۚ إِنَّ ٱللَّهَ يَغْفِرُ ٱلذُّنُوبَ جَمِيعًا ۚ إِنَّهُۥ هُوَ ٱلْغَفُورُ ٱلرَّحِيمُ ﴿٥٣﴾", "Say, \"O My servants who have transgressed against themselves [by sinning], do not despair of the mercy of Allah. Indeed, Allah forgives all sins. Indeed, it is He who is the Forgiving, the Merciful.\"", "Az-Zumar", "39:53"),
        Verse("وَمَن يَعْمَلْ سُوٓءًا أَوْ يَظْلِمْ نَفْسَهُۥ ثُمَّ يَسْتَغْفِرِ ٱللَّهَ يَجِدِ ٱللَّهَ غَفُورًۭا رَّحِيمًۭا ﴿١١٠﴾", "And whoever does a wrong or wrongs himself but then seeks forgiveness of Allah will find Allah Forgiving and Merciful.", "An-Nisaa", "4:110"),
        Verse("إِلَّا مَن تَابَ وَءَامَنَ وَعَمِلَ عَمَلًۭا صَٰلِحًۭا فَأُو۟لَٰٓئِكَ يُبَدِّلُ ٱللَّهُ سَيِّـَٔاتِهِمْ حَسَنَٰتٍۢ ۗ وَكَانَ ٱللَّهُ غَفُورًۭا رَّحِيمًۭا ﴿٧٠﴾", "Except for those who repent, believe and do righteous work. For them Allah will replace their evil deeds with good. And ever is Allah Forgiving and Merciful.", "Al-Furqaan", "25:70"),
        Verse("إِنَّ ٱلْحَسَنَٰتِ يُذْهِبْنَ ٱلسَّيِّـَٔاتِ", "Indeed, good deeds do away with misdeeds.", "Hud", "11:114"),
        Verse("إِنَّ ٱللَّهَ يُحِبُّ ٱلتَّوَّٰبِينَ وَيُحِبُّ ٱلْمُتَطَهِّرِينَ", "Indeed, Allah loves those who are constantly repentant and loves those who purify themselves.", "Al-Baqara", "2:222")
    )

    /** Steadiness for the long road: Home, milestones, check-ins. */
    val STRENGTH: List<Verse> = listOf(
        Verse("فَإِنَّ مَعَ ٱلْعُسْرِ يُسْرًا ﴿٥﴾ إِنَّ مَعَ ٱلْعُسْرِ يُسْرًۭا ﴿٦﴾", "For indeed, with hardship [will be] ease. Indeed, with hardship [will be] ease.", "Ash-Sharh", "94:5-6"),
        Verse("لَا يُكَلِّفُ ٱللَّهُ نَفْسًا إِلَّا وُسْعَهَا", "Allah does not charge a soul except [with that within] its capacity.", "Al-Baqara", "2:286"),
        Verse("وَلَا تَهِنُوا۟ وَلَا تَحْزَنُوا۟ وَأَنتُمُ ٱلْأَعْلَوْنَ إِن كُنتُم مُّؤْمِنِينَ ﴿١٣٩﴾", "So do not weaken and do not grieve, and you will be superior if you are [true] believers.", "Aal-i-Imraan", "3:139"),
        Verse("يَٰٓأَيُّهَا ٱلَّذِينَ ءَامَنُوا۟ ٱصْبِرُوا۟ وَصَابِرُوا۟ وَرَابِطُوا۟ وَٱتَّقُوا۟ ٱللَّهَ لَعَلَّكُمْ تُفْلِحُونَ ﴿٢٠٠﴾", "O you who have believed, persevere and endure and remain stationed and fear Allah that you may be successful.", "Aal-i-Imraan", "3:200"),
        Verse("إِنَّ ٱللَّهَ مَعَ ٱلَّذِينَ ٱتَّقَوا۟ وَّٱلَّذِينَ هُم مُّحْسِنُونَ ﴿١٢٨﴾", "Indeed, Allah is with those who fear Him and those who are doers of good.", "An-Nahl", "16:128"),
        Verse("قَدْ أَفْلَحَ مَن زَكَّىٰهَا ﴿٩﴾ وَقَدْ خَابَ مَن دَسَّىٰهَا ﴿١٠﴾", "He has succeeded who purifies it, And he has failed who instills it [with corruption].", "Ash-Shams", "91:9-10"),
        Verse("وَٱسْتَعِينُوا۟ بِٱلصَّبْرِ وَٱلصَّلَوٰةِ ۚ وَإِنَّهَا لَكَبِيرَةٌ إِلَّا عَلَى ٱلْخَٰشِعِينَ ﴿٤٥﴾", "And seek help through patience and prayer, and indeed, it is difficult except for the humbly submissive [to Allah]", "Al-Baqara", "2:45"),
        Verse("وَمَن يَتَوَكَّلْ عَلَى ٱللَّهِ فَهُوَ حَسْبُهُۥٓ", "And whoever relies upon Allah - then He is sufficient for him.", "At-Talaaq", "65:3")
    )

    /** On the page-closed notice: "a way out". */
    val WAY_OUT: Verse = Verse("وَمَن يَتَّقِ ٱللَّهَ يَجْعَل لَّهُۥ مَخْرَجًۭا", "And whoever fears Allah - He will make for him a way out.", "At-Talaaq", "65:2")

    /** Remembrances for the urge flow's counter, the refuge first (16:98, 7:200). */
    val DHIKR: List<Dhikr> = listOf(
        Dhikr("أَعُوذُ بِاللَّهِ مِنَ الشَّيْطَانِ الرَّجِيمِ", "I seek refuge in Allah from Satan, the expelled.", 3),
        Dhikr("لَا حَوْلَ وَلَا قُوَّةَ إِلَّا بِاللَّهِ", "There is no might and no power except with Allah."),
        Dhikr("أَسْتَغْفِرُ اللَّهَ", "I ask Allah for forgiveness."),
        Dhikr("سُبْحَانَ اللَّهِ", "Glory be to Allah."),
        Dhikr("الْحَمْدُ لِلَّهِ", "All praise is for Allah."),
        Dhikr("اللَّهُ أَكْبَرُ", "Allah is the Greatest."),
        Dhikr("لَا إِلَٰهَ إِلَّا اللَّهُ", "There is no god but Allah.")
    )

    /** Every verse, for the verse of the day. */
    val ALL: List<Verse> get() = STRENGTH + URGE + SLIP

    /** The same verse all day, another one the next day. [epochDay] counts days since 1970-01-01. */
    fun verseOfTheDay(epochDay: Long): Verse = ALL[Math.floorMod(epochDay, ALL.size.toLong()).toInt()]

    /** A verse from [list] that stays the same within each [periodMs]. */
    fun rotating(list: List<Verse>, nowMs: Long, periodMs: Long = 60 * 60 * 1000L): Verse =
        list[Math.floorMod(nowMs / periodMs, list.size.toLong()).toInt()]
}
