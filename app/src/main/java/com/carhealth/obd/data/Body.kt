package com.carhealth.obd.data

/** The shape of the car, which decides the picture that stands for it. */
enum class Body(val label: String, private val models: String) {
    // Longer names win over shorter ones, and for equal lengths the first type here wins: a Swift Dzire is a sedan.
    SEDAN(
        "Sedan",
        "dzire, aura, amaze, verna, city, ciaz, slavia, virtus, tigor, xcent, vento, rapid, aspire, zest, etios, corolla, civic, octavia, " +
            "sunny, elantra, jetta, accent, indigo, fiesta, linea, sx4, esteem, superb, camry, laura, cruze, ameo, manza, scala, passat, accord",
    ),
    HATCHBACK(
        "Hatchback",
        "swift, baleno, i20, i10, grand i10, nios, wagon r, alto, celerio, ignis, tiago, altroz, polo, kwid, glanza, santro, jazz, brio, figo, " +
            "micra, ritz, s presso, eon, zen, zen estilo, indica, bolt, etios liva, liva, punto, fabia, a star, beat, spark, nano, pulse, redi go, maruti 800",
    ),
    SUV5(
        "5-seater SUV",
        "creta, seltos, brezza, venue, sonet, nexon, punch, exter, fronx, grand vitara, vitara, hyryder, taisor, kushaq, taigun, kylaq, astor, " +
            "harrier, curvv, compass, tucson, thar, jimny, xuv 300, xuv 3xo, 3xo, duster, kiger, magnite, ecosport, elevate, kicks, wr v, cr v, " +
            "terrano, captur, hector, s cross, sierra, syros, basalt, kuv 100, windsor, zs ev, sportage, tiguan, karoq, be 6, xev 9e",
    ),
    SUV7(
        "7-seater SUV",
        "innova, crysta, hycross, ertiga, xl6, safari, alcazar, carens, clavis, xuv 700, xuv 500, scorpio, scorpio n, bolero, hexa, fortuner, " +
            "endeavour, hector plus, triber, marazzo, rumion, invicto, carnival, tavera, xylo, sumo, gloster, meridian, kodiaq, tuv 300 plus, " +
            "lodgy, mobilio, br v, aria, pajero, xuv 7xo, xev 9s, eeco",
    );

    companion object {
        private val names = entries
            .flatMap { body -> body.models.split(", ").map { name -> Triple(name.length, Regex("(?<![a-z0-9])" + name.replace(" ", "[ -]?") + "(?![a-z0-9])"), body) } }
            .sortedByDescending { it.first }

        /** The body type of a model sold in India, or null for a name that is not in the lists. */
        fun guess(name: String): Body? = name.lowercase().let { text -> names.firstOrNull { it.second.containsMatchIn(text) }?.third }
    }
}
