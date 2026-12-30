package com.applemusicoffline.app.data

/**
 * 100% Free, 0ms instant curated filmography, alias, typo-tolerance (Sorensen-Dice bigrams),
 * and cover/karaoke filtering index modeled after the Massify architecture guide.
 *
 * Solves the missing-actor problem in Apple iTunes (which indexes Music Directors and Playback
 * Singers under artistName, never film actors) so tapping any popular actor or actress opens
 * their movie list in 0ms with zero blocking network calls!
 */
object MassifyCatalogIndex {

    private val NON_ALNUM = Regex("""[^a-z0-9]""")

    private val COVER_KARAOKE_REGEX = Regex(
        """\b(karaoke|ringtone|8-?bit|lullaby version|piano cover|guitar cover|flute cover|violin cover|tribute to|in the style of|lo-?fi flip|slowed\s*\+?\s*reverb|instrumental cover|cover version|bgm cover)\b""",
        RegexOption.IGNORE_CASE
    )

    fun isLikelyCoverOrKaraoke(title: String, album: String = "", artist: String = ""): Boolean {
        if (title.isBlank() && album.isBlank()) return false
        return COVER_KARAOKE_REGEX.containsMatchIn(title) ||
            COVER_KARAOKE_REGEX.containsMatchIn(album) ||
            COVER_KARAOKE_REGEX.containsMatchIn(artist)
    }

    /**
     * Sorensen-Dice bigram similarity coefficient in [0.0, 1.0].
     * Tolerates real-world spelling mistakes like 'devargonda' vs 'deverakonda',
     * 'abhyankar' vs 'abhyankkar', 'ar rahuman' vs 'ar rahman'.
     */
    fun diceSimilarity(a: String, b: String): Double {
        val ca = NON_ALNUM.replace(a.lowercase(), "")
        val cb = NON_ALNUM.replace(b.lowercase(), "")
        if (ca.length < 3 || cb.length < 3) return 0.0
        val mapA = HashMap<String, Int>()
        for (i in 0 until ca.length - 1) {
            val bg = ca.substring(i, i + 2)
            mapA[bg] = (mapA[bg] ?: 0) + 1
        }
        val mapB = HashMap<String, Int>()
        for (i in 0 until cb.length - 1) {
            val bg = cb.substring(i, i + 2)
            mapB[bg] = (mapB[bg] ?: 0) + 1
        }
        var overlap = 0
        for ((bg, cntA) in mapA) {
            val cntB = mapB[bg] ?: 0
            if (cntB > 0) overlap += minOf(cntA, cntB)
        }
        return (2.0 * overlap) / ((ca.length - 1) + (cb.length - 1))
    }

    val DIRECTOR_ALIASES: Map<String, String> = mapOf(
        "arr" to "A. R. Rahman",
        "ar rahman" to "A. R. Rahman",
        "ar rahuman" to "A. R. Rahman",
        "rahman" to "A. R. Rahman",
        "ani" to "Anirudh Ravichander",
        "anirudh" to "Anirudh Ravichander",
        "u1" to "Yuvan Shankar Raja",
        "ysr" to "Yuvan Shankar Raja",
        "yuvan" to "Yuvan Shankar Raja",
        "sai abi" to "Sai Abhyankkar",
        "sai abhi" to "Sai Abhyankkar",
        "sai abhyankar" to "Sai Abhyankkar",
        "gvp" to "G. V. Prakash Kumar",
        "gv prakash" to "G. V. Prakash Kumar",
        "dsp" to "Devi Sri Prasad",
        "thaman" to "S. Thaman",
        "s thaman" to "S. Thaman",
        "thaman s" to "S. Thaman",
        "ss thaman" to "S. Thaman",
        "raja" to "Ilaiyaraaja",
        "ilayaraja" to "Ilaiyaraaja",
        "sana" to "Santhosh Narayanan",
        "santosh narayanan" to "Santhosh Narayanan",
        "keeravani" to "M. M. Keeravani",
        "mm keeravani" to "M. M. Keeravani",
        "harris" to "Harris Jayaraj",
        "imman" to "D. Imman"
    )

    val MOVIE_ALIASES: Map<String, String> = mapOf(
        "ps1" to "Ponniyin Selvan - Part 1",
        "ps2" to "Ponniyin Selvan - Part 2",
        "vtv" to "Vinnaithaandi Varuvaayaa",
        "kgf" to "K.G.F: Chapter 1",
        "kgf2" to "K.G.F: Chapter 2",
        "goat" to "The Greatest of All Time",
        "vip" to "Velaiilla Pattadhari",
        "rrr" to "RRR"
    )

    fun resolveDirectorAlias(query: String): String? {
        val norm = query.lowercase().replace(Regex("""\s+"""), " ").trim()
        DIRECTOR_ALIASES[norm]?.let { return it }
        if (norm.length >= 5) {
            return DIRECTOR_ALIASES.entries
                .map { (alias, target) -> target to diceSimilarity(norm, alias) }
                .filter { it.second >= 0.72 }
                .maxByOrNull { it.second }
                ?.first
        }
        return null
    }

    private fun m(title: String, year: Int, lang: String = "Tamil") =
        PersonMovie(title = title, year = year, language = lang)

    /**
     * Curated instant (0ms) movie lists for popular actors & actresses.
     * Enriched live in the background by JioSaavn, Apple Music & Wikipedia.
     */
    val CURATED_ACTOR_MOVIES: Map<String, List<PersonMovie>> = mapOf(
        "vijay" to listOf(
            m("Jana Nayagan", 2026), m("The Greatest of All Time", 2024), m("Leo", 2023),
            m("Varisu", 2023), m("Beast", 2022), m("Master", 2021), m("Bigil", 2019),
            m("Sarkar", 2018), m("Mersal", 2017), m("Bairavaa", 2017), m("Theri", 2016),
            m("Puli", 2015), m("Kaththi", 2014), m("Jilla", 2014), m("Thalaivaa", 2013),
            m("Thuppakki", 2012), m("Nanban", 2012), m("Velayudham", 2011), m("Kaavalan", 2011),
            m("Sura", 2010), m("Vettaikaaran", 2009), m("Villu", 2009), m("Kuruvi", 2008),
            m("Azhagiya Tamil Magan", 2007), m("Pokkiri", 2007), m("Aathi", 2006),
            m("Sivakasi", 2005), m("Sachien", 2005), m("Thirupaachi", 2005),
            m("Madhurey", 2004), m("Ghilli", 2004), m("Udhaya", 2004),
            m("Thirumalai", 2003), m("Vaseegara", 2003), m("Youth", 2002),
            m("Badri", 2001), m("Friends", 2001), m("Kushi", 2000)
        ),
        "ajith kumar" to listOf(
            m("Good Bad Ugly", 2025), m("Vidaamuyarchi", 2025), m("Thunivu", 2023),
            m("Valimai", 2022), m("Nerkonda Paarvai", 2019), m("Viswasam", 2019),
            m("Vivegam", 2017), m("Vedalam", 2015), m("Yennai Arindhaal", 2015),
            m("Veeram", 2014), m("Arrambam", 2013), m("Billa II", 2012),
            m("Mankatha", 2011), m("Asal", 2010), m("Aegan", 2008), m("Billa", 2007),
            m("Varalaru", 2006), m("Attagasam", 2004), m("Villain", 2002),
            m("Dheena", 2001), m("Kandukondain Kandukondain", 2000), m("Vaalee", 1999),
            m("Amarkalam", 1999), m("Kadhal Kottai", 1996)
        ),
        "rajinikanth" to listOf(
            m("Coolie", 2025), m("Vettaiyan", 2024), m("Lal Salaam", 2024),
            m("Jailer", 2023), m("Annaatthe", 2021), m("Darbar", 2020), m("Petta", 2019),
            m("2.0", 2018), m("Kaala", 2018), m("Kabali", 2016), m("Lingaa", 2014),
            m("Enthiran", 2010), m("Sivaji: The Boss", 2007), m("Chandramukhi", 2005),
            m("Baba", 2002), m("Padayappa", 1999), m("Muthu", 1995), m("Baashha", 1995),
            m("Annamalai", 1992), m("Thalapathi", 1991)
        ),
        "kamal haasan" to listOf(
            m("Thug Life", 2025), m("Indian 2", 2024), m("Kalki 2898 AD", 2024, "Telugu"),
            m("Vikram", 2022), m("Vishwaroopam II", 2018), m("Thoongaa Vanam", 2015),
            m("Papanasam", 2015), m("Uttama Villain", 2015), m("Vishwaroopam", 2013),
            m("Dasavathaaram", 2008), m("Vettaiyaadu Vilaiyaadu", 2006), m("Vasool Raja MBBS", 2004),
            m("Virumaandi", 2004), m("Anbe Sivam", 2003), m("Panchatanthiram", 2002),
            m("Aalavandhan", 2001), m("Hey Ram", 2000), m("Indian", 1996),
            m("Avvai Shanmugi", 1996), m("Thevar Magan", 1992), m("Nayakan", 1987)
        ),
        "suriya" to listOf(
            m("Kanguva", 2024), m("Etharkkum Thunindhavan", 2022), m("Jai Bhim", 2021),
            m("Soorarai Pottru", 2020), m("Kaappaan", 2019), m("NGK", 2019),
            m("Thaanaa Serndha Koottam", 2018), m("Si3", 2017), m("24", 2016),
            m("Anjaan", 2014), m("Singam II", 2013), m("Maattrraan", 2012),
            m("7aum Arivu", 2011), m("Singam", 2010), m("Ayan", 2009),
            m("Vaaranam Aayiram", 2008), m("Sillunu Oru Kaadhal", 2006), m("Ghajini", 2005),
            m("Kaakha Kaakha", 2003), m("Mounam Pesiyadhe", 2002)
        ),
        "dhanush" to listOf(
            m("Raayan", 2024), m("Captain Miller", 2024), m("Vaathi", 2023),
            m("Naane Varuvean", 2022), m("Thiruchitrambalam", 2022), m("Atrangi Re", 2021, "Hindi"),
            m("Karnan", 2021), m("Jagame Thandhiram", 2021), m("Asuran", 2019),
            m("Vada Chennai", 2018), m("Maari 2", 2018), m("VIP 2", 2017),
            m("Maari", 2015), m("Anegan", 2015), m("Velaiilla Pattadhari", 2014),
            m("Raanjhanaa", 2013, "Hindi"), m("Maryan", 2013), m("3", 2012),
            m("Aadukalam", 2011), m("Polladhavan", 2007)
        ),
        "vikram" to listOf(
            m("Thangalaan", 2024), m("Ponniyin Selvan: II", 2023), m("Ponniyin Selvan: I", 2022),
            m("Cobra", 2022), m("Mahaan", 2022), m("Kadaram Kondan", 2019),
            m("Saamy Square", 2018), m("Iru Mugan", 2016), m("I", 2015),
            m("Deiva Thirumagal", 2011), m("Raavanan", 2010), m("Kanthaswamy", 2009),
            m("Anniyan", 2005), m("Pithamagan", 2003), m("Saamy", 2003),
            m("Dhool", 2003), m("Gemini", 2002), m("Sethu", 1999)
        ),
        "allu arjun" to listOf(
            m("Pushpa 2: The Rule", 2024, "Telugu"), m("Pushpa: The Rise", 2021, "Telugu"),
            m("Ala Vaikunthapurramuloo", 2020, "Telugu"), m("Sarrainodu", 2016, "Telugu"),
            m("S/O Satyamurthy", 2015, "Telugu"), m("Race Gurram", 2014, "Telugu"),
            m("Julayi", 2012, "Telugu"), m("Arya 2", 2009, "Telugu"),
            m("Desamuduru", 2007, "Telugu"), m("Happy", 2006, "Telugu"),
            m("Bunny", 2005, "Telugu"), m("Arya", 2004, "Telugu")
        ),
        "prabhas" to listOf(
            m("Kalki 2898 AD", 2024, "Telugu"), m("Salaar: Part 1", 2023, "Telugu"),
            m("Adipurush", 2023, "Hindi"), m("Radhe Shyam", 2022, "Telugu"),
            m("Saaho", 2019, "Telugu"), m("Baahubali 2: The Conclusion", 2017, "Telugu"),
            m("Baahubali: The Beginning", 2015, "Telugu"), m("Mirchi", 2013, "Telugu"),
            m("Darling", 2010, "Telugu"), m("Chatrapathi", 2005, "Telugu"),
            m("Varsham", 2004, "Telugu")
        ),
        "mahesh babu" to listOf(
            m("Guntur Kaaram", 2024, "Telugu"), m("Sarkaru Vaari Paata", 2022, "Telugu"),
            m("Sarileru Neekevvaru", 2020, "Telugu"), m("Maharshi", 2019, "Telugu"),
            m("Bharat Ane Nenu", 2018, "Telugu"), m("Srimanthudu", 2015, "Telugu"),
            m("1: Nenokkadine", 2014, "Telugu"), m("Businessman", 2012, "Telugu"),
            m("Dookudu", 2011, "Telugu"), m("Khaleja", 2010, "Telugu"),
            m("Pokiri", 2006, "Telugu"), m("Athadu", 2005, "Telugu"), m("Okkadu", 2003, "Telugu")
        ),
        "mohanlal" to listOf(
            m("Empuraan", 2025, "Malayalam"), m("Malaikottai Vaaliban", 2024, "Malayalam"),
            m("Neru", 2023, "Malayalam"), m("Bro Daddy", 2022, "Malayalam"),
            m("Drishyam 2", 2021, "Malayalam"), m("Lucifer", 2019, "Malayalam"),
            m("Pulimurugan", 2016, "Malayalam"), m("Oppam", 2016, "Malayalam"),
            m("Drishyam", 2013, "Malayalam"), m("Spadikam", 1995, "Malayalam"),
            m("Manichitrathazhu", 1993, "Malayalam")
        ),
        "mammootty" to listOf(
            m("Turbo", 2024, "Malayalam"), m("Bramayugam", 2024, "Malayalam"),
            m("Kaathal - The Core", 2023, "Malayalam"), m("Kannur Squad", 2023, "Malayalam"),
            m("Bheeshma Parvam", 2022, "Malayalam"), m("Rorschach", 2022, "Malayalam"),
            m("Big B", 2007, "Malayalam"), m("Rajamanikyam", 2005, "Malayalam"),
            m("Thalapathi", 1991, "Tamil")
        ),
        "shah rukh khan" to listOf(
            m("Dunki", 2023, "Hindi"), m("Jawan", 2023, "Hindi"), m("Pathaan", 2023, "Hindi"),
            m("Raees", 2017, "Hindi"), m("Dilwale", 2015, "Hindi"), m("Chennai Express", 2013, "Hindi"),
            m("Jab Tak Hai Jaan", 2012, "Hindi"), m("Ra.One", 2011, "Hindi"),
            m("My Name Is Khan", 2010, "Hindi"), m("Om Shanti Om", 2007, "Hindi"),
            m("Veer-Zaara", 2004, "Hindi"), m("Swades", 2004, "Hindi"),
            m("Kal Ho Naa Ho", 2003, "Hindi"), m("Devdas", 2002, "Hindi"),
            m("Dil Se..", 1998, "Hindi"), m("Dilwale Dulhania Le Jayenge", 1995, "Hindi")
        ),
        "salman khan" to listOf(
            m("Tiger 3", 2023, "Hindi"), m("Bharat", 2019, "Hindi"),
            m("Tiger Zinda Hai", 2017, "Hindi"), m("Sultan", 2016, "Hindi"),
            m("Bajrangi Bhaijaan", 2015, "Hindi"), m("Kick", 2014, "Hindi"),
            m("Ek Tha Tiger", 2012, "Hindi"), m("Dabangg", 2010, "Hindi"),
            m("Wanted", 2009, "Hindi"), m("Tere Naam", 2003, "Hindi"),
            m("Hum Dil De Chuke Sanam", 1999, "Hindi")
        ),
        "trisha" to listOf(
            m("Vidaamuyarchi", 2025), m("Leo", 2023), m("Ponniyin Selvan: II", 2023),
            m("Ponniyin Selvan: I", 2022), m("96", 2018), m("Kodi", 2016),
            m("Yennai Arindhaal", 2015), m("Mankatha", 2011),
            m("Vinnaithaandi Varuvaayaa", 2010), m("Abhiyum Naanum", 2008),
            m("Unnakum Ennakum", 2006), m("Aaru", 2005), m("Thirupaachi", 2005),
            m("Ghilli", 2004), m("Saamy", 2003), m("Lesa Lesa", 2003)
        ),
        "nayanthara" to listOf(
            m("Annapoorani", 2023), m("Jawan", 2023, "Hindi"), m("Connect", 2022),
            m("Kaathuvaakula Rendu Kaadhal", 2022), m("Annaatthe", 2021),
            m("Darbar", 2020), m("Bigil", 2019), m("Viswasam", 2019),
            m("Imaikkaa Nodigal", 2018), m("Aramm", 2017), m("Naanum Rowdy Dhaan", 2015),
            m("Thani Oruvan", 2015), m("Raja Rani", 2013), m("Billa", 2007),
            m("Ghajini", 2005), m("Chandramukhi", 2005)
        ),
        "samantha" to listOf(
            m("Kushi", 2023, "Telugu"), m("Shaakuntalam", 2023, "Telugu"),
            m("Yashoda", 2022, "Telugu"), m("Kaathuvaakula Rendu Kaadhal", 2022),
            m("Pushpa: The Rise", 2021, "Telugu"), m("Majili", 2019, "Telugu"),
            m("Oh! Baby", 2019, "Telugu"), m("Rangasthalam", 2018, "Telugu"),
            m("Mersal", 2017), m("Theri", 2016), m("24", 2016),
            m("Kaththi", 2014), m("Eega", 2012, "Telugu"), m("Neethaane En Ponvasantham", 2012)
        ),
        "sai pallavi" to listOf(
            m("Thandel", 2025, "Telugu"), m("Amaran", 2024), m("Gargi", 2022),
            m("Virata Parvam", 2022, "Telugu"), m("Shyam Singha Roy", 2021, "Telugu"),
            m("Love Story", 2021, "Telugu"), m("Maari 2", 2018),
            m("Fidaa", 2017, "Telugu"), m("Kali", 2016, "Malayalam"), m("Premam", 2015, "Malayalam")
        ),
        "keerthy suresh" to listOf(
            m("Baby John", 2024, "Hindi"), m("Raghu Thatha", 2024), m("Maamannan", 2023),
            m("Dasara", 2023, "Telugu"), m("Sarkaru Vaari Paata", 2022, "Telugu"),
            m("Annaatthe", 2021), m("Sarkar", 2018), m("Mahanati", 2018, "Telugu"),
            m("Thaanaa Serndha Koottam", 2018), m("Bairavaa", 2017), m("Remo", 2016),
            m("Rajinimurugan", 2016)
        ),
        "rashmika mandanna" to listOf(
            m("Chhaava", 2025, "Hindi"), m("Pushpa 2: The Rule", 2024, "Telugu"),
            m("Animal", 2023, "Hindi"), m("Varisu", 2023), m("Sita Ramam", 2022, "Telugu"),
            m("Pushpa: The Rise", 2021, "Telugu"), m("Sulthan", 2021),
            m("Sarileru Neekevvaru", 2020, "Telugu"), m("Dear Comrade", 2019, "Telugu"),
            m("Geetha Govindam", 2018, "Telugu"), m("Kirik Party", 2016, "Kannada")
        ),
        "anushka shetty" to listOf(
            m("Miss Shetty Mr Polishetty", 2023, "Telugu"), m("Bhaagamathie", 2018, "Telugu"),
            m("Baahubali 2: The Conclusion", 2017, "Telugu"), m("Si3", 2017),
            m("Baahubali: The Beginning", 2015, "Telugu"), m("Yennai Arindhaal", 2015),
            m("Lingaa", 2014), m("Mirchi", 2013, "Telugu"), m("Singam", 2010),
            m("Arundhati", 2009, "Telugu")
        ),
        "tamannaah" to listOf(
            m("Stree 2", 2024, "Hindi"), m("Aranmanai 4", 2024), m("Jailer", 2023),
            m("Baahubali 2: The Conclusion", 2017, "Telugu"), m("Devi", 2016),
            m("Baahubali: The Beginning", 2015, "Telugu"), m("Veeram", 2014),
            m("100% Love", 2011, "Telugu"), m("Paiyaa", 2010), m("Ayan", 2009)
        ),
        "jyothika" to listOf(
            m("Srikanth", 2024, "Hindi"), m("Shaitaan", 2024, "Hindi"),
            m("Kaathal - The Core", 2023, "Malayalam"), m("Ponmagal Vandhal", 2020),
            m("Raatchasi", 2019), m("Kaatrin Mozhi", 2018), m("36 Vayadhinile", 2015),
            m("Mozhi", 2007), m("Vettaiyaadu Vilaiyaadu", 2006), m("Chandramukhi", 2005),
            m("Kaakha Kaakha", 2003), m("Kushi", 2000), m("Vaalee", 1999)
        ),
        "shruti haasan" to listOf(
            m("Salaar: Part 1", 2023, "Telugu"), m("Waltair Veerayya", 2023, "Telugu"),
            m("Veera Simha Reddy", 2023, "Telugu"), m("Krack", 2021, "Telugu"),
            m("Si3", 2017), m("Vedalam", 2015), m("Puli", 2015),
            m("Race Gurram", 2014, "Telugu"), m("Gabbar Singh", 2012, "Telugu"),
            m("3", 2012), m("7aum Arivu", 2011)
        ),
        "pooja hegde" to listOf(
            m("Deva", 2025, "Hindi"), m("Beast", 2022), m("Radhe Shyam", 2022, "Telugu"),
            m("Most Eligible Bachelor", 2021, "Telugu"), m("Ala Vaikunthapurramuloo", 2020, "Telugu"),
            m("Maharshi", 2019, "Telugu"), m("Aravinda Sametha", 2018, "Telugu"),
            m("Duvvada Jagannadham", 2017, "Telugu"), m("Mugamoodi", 2012)
        ),
        "deepika padukone" to listOf(
            m("Kalki 2898 AD", 2024, "Telugu"), m("Fighter", 2024, "Hindi"),
            m("Jawan", 2023, "Hindi"), m("Pathaan", 2023, "Hindi"),
            m("Padmaavat", 2018, "Hindi"), m("Bajirao Mastani", 2015, "Hindi"),
            m("Tamasha", 2015, "Hindi"), m("Piku", 2015, "Hindi"),
            m("Chennai Express", 2013, "Hindi"), m("Yeh Jawaani Hai Deewani", 2013, "Hindi"),
            m("Goliyon Ki Raasleela Ram-Leela", 2013, "Hindi"), m("Om Shanti Om", 2007, "Hindi")
        ),
        "alia bhatt" to listOf(
            m("Jigra", 2024, "Hindi"), m("Rocky Aur Rani Kii Prem Kahaani", 2023, "Hindi"),
            m("Brahmāstra", 2022, "Hindi"), m("Gangubai Kathiawadi", 2022, "Hindi"),
            m("RRR", 2022, "Telugu"), m("Gully Boy", 2019, "Hindi"),
            m("Raazi", 2018, "Hindi"), m("Udta Punjab", 2016, "Hindi"),
            m("Dear Zindagi", 2016, "Hindi"), m("Highway", 2014, "Hindi"),
            m("2 States", 2014, "Hindi"), m("Student of the Year", 2012, "Hindi")
        ),
        "vijay deverakonda" to listOf(
            m("The Family Star", 2024, "Telugu"), m("Kushi", 2023, "Telugu"),
            m("Liger", 2022, "Telugu"), m("Dear Comrade", 2019, "Telugu"),
            m("Geetha Govindam", 2018, "Telugu"), m("Taxiwaala", 2018, "Telugu"),
            m("Arjun Reddy", 2017, "Telugu"), m("Pelli Choopulu", 2016, "Telugu")
        )
    )

    /**
     * 0ms instant lookup for curated actor/actress filmographies (supports aliases & typos!).
     */
    fun findCuratedMoviesForPerson(personName: String): List<PersonMovie> {
        val norm = personName.lowercase().trim()
        CURATED_ACTOR_MOVIES[norm]?.let { return it }
        val compact = NON_ALNUM.replace(norm, "")
        CURATED_ACTOR_MOVIES.entries.firstOrNull { (k, _) ->
            NON_ALNUM.replace(k, "") == compact
        }?.let { return it.value }
        if (compact.length >= 5) {
            return CURATED_ACTOR_MOVIES.entries
                .map { (k, v) -> v to diceSimilarity(norm, k) }
                .filter { it.second >= 0.72 }
                .maxByOrNull { it.second }
                ?.first
                .orEmpty()
        }
        return emptyList()
    }
}
