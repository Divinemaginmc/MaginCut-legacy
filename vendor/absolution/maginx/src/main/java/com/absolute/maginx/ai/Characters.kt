package com.absolute.maginx.ai

/**
 * Famous characters described by their LOOKS, because free image models often don't know names ("saitama" alone gave a
 * random blond fighter). Added to the image prompt (and given to the planner as a reference). Pure and unit-tested.
 */
object Characters {
    private class C(val names: List<String>, val looks: String)

    private val all = listOf(
        C(listOf("saitama", "one punch man", "one-punch man", "onepunch man"), "Saitama from One Punch Man: completely bald shiny round head with no hair at all, plain calm face with simple eyes, yellow one-piece hero jumpsuit with a zip, white cape, red gloves, red boots, black belt with round gold buckle"),
        C(listOf("genos"), "Genos from One Punch Man: young cyborg with short spiky blond hair, black sclera with yellow irises, metal cyborg arms and shoulders in black and silver"),
        C(listOf("goku", "son goku", "kakarot"), "Goku from Dragon Ball: spiky black hair (golden glowing spiky hair if Super Saiyan), orange gi with blue undershirt, blue wristbands and belt, blue boots, muscular, confident grin"),
        C(listOf("vegeta"), "Vegeta from Dragon Ball: tall upward black flame-shaped hair with widow's peak, blue bodysuit, white gloves and boots, white armour chest plate, arrogant scowl"),
        C(listOf("gohan"), "Gohan from Dragon Ball: spiky black hair, purple gi with red belt, or orange-blue gi like Goku"),
        C(listOf("naruto", "naruto uzumaki"), "Naruto Uzumaki: spiky bright blond hair, blue eyes, three whisker marks on each cheek, orange and black jumpsuit, blue Hidden Leaf forehead protector with metal plate"),
        C(listOf("sasuke"), "Sasuke Uchiha from Naruto: spiky black hair with long bangs, red Sharingan eyes, white open-collar shirt, purple rope belt, katana"),
        C(listOf("kakashi"), "Kakashi Hatake from Naruto: spiky silver hair tilted to one side, dark mask covering lower face, forehead protector over left eye, green flak vest"),
        C(listOf("itachi"), "Itachi Uchiha from Naruto: long black hair in a low ponytail, red Sharingan eyes, lines under the eyes, black cloak with red clouds"),
        C(listOf("luffy", "monkey d luffy", "monkey d. luffy"), "Monkey D. Luffy from One Piece: messy black hair, straw hat with red band, scar under left eye, open red vest showing an X-shaped chest scar, blue shorts, sandals, big grin"),
        C(listOf("zoro", "roronoa zoro"), "Roronoa Zoro from One Piece: short green hair, scar over left eye, three katanas, white shirt, green sash, black bandana on arm"),
        C(listOf("ichigo"), "Ichigo Kurosaki from Bleach: spiky orange hair, black shinigami robe, huge cleaver-like sword Zangetsu"),
        C(listOf("gojo", "satoru gojo"), "Satoru Gojo from Jujutsu Kaisen: white spiky hair, black blindfold or round black sunglasses, bright blue eyes, tall, black high-collar uniform"),
        C(listOf("sukuna"), "Ryomen Sukuna from Jujutsu Kaisen: pink spiky hair, black tattoo lines on face and body, extra eyes under the main eyes, white kimono, evil grin"),
        C(listOf("itadori", "yuji itadori"), "Yuji Itadori from Jujutsu Kaisen: short spiky pink hair with dark undercut, black high-collar school uniform with red hood"),
        C(listOf("tanjiro"), "Tanjiro Kamado from Demon Slayer: burgundy hair, scar on forehead, hanafuda earrings, green and black checkered haori over black uniform, katana"),
        C(listOf("nezuko"), "Nezuko Kamado from Demon Slayer: long black hair fading to orange, pink eyes, bamboo muzzle, pink kimono with hemp-leaf pattern"),
        C(listOf("levi ackerman", "captain levi"), "Levi Ackerman from Attack on Titan: short black undercut hair, sharp grey eyes, Survey Corps jacket with wings emblem, harness straps, twin blades"),
        C(listOf("eren", "eren yeager"), "Eren Yeager from Attack on Titan: brown hair (shoulder-length in later seasons), green eyes, Survey Corps jacket with wings emblem"),
        C(listOf("light yagami"), "Light Yagami from Death Note: neat brown hair, school uniform or brown suit, holding a black notebook, sly smile"),
        C(listOf("ryuk"), "Ryuk from Death Note: tall shinigami with wild black spiky hair, pale blue-grey skin, huge grin, yellow-red eyes, black feathered outfit, eating an apple"),
        C(listOf("all might"), "All Might from My Hero Academia: huge muscular hero, blond hair with two tall antenna-like bangs, shadowed eyes, giant smile, red blue and white costume"),
        C(listOf("deku", "izuku midoriya"), "Izuku Midoriya (Deku) from My Hero Academia: messy dark green hair, freckles, green hero suit with white gloves and red shoes, green lightning"),
        C(listOf("sung jinwoo", "sung jin-woo", "jinwoo", "jin-woo", "shadow monarch"), "Sung Jinwoo from Solo Leveling: short black hair, glowing purple-blue eyes, long black coat, dark shadow soldiers rising behind him, purple aura"),
        C(listOf("pikachu"), "Pikachu: small round yellow mouse Pokemon, long black-tipped ears, red cheek circles, lightning-bolt tail"),
        C(listOf("mario", "super mario"), "Super Mario: short plump Italian plumber, red cap with M logo, thick black moustache, red shirt, blue overalls with gold buttons, white gloves"),
        C(listOf("sonic"), "Sonic the Hedgehog: blue hedgehog with swept-back spikes, green eyes, peach muzzle, white gloves, red sneakers with white strap"),
        C(listOf("spider-man", "spiderman", "spider man"), "Spider-Man: full red and blue suit with black web lines, large white eye lenses, spider emblem on chest"),
        C(listOf("batman"), "Batman: black and dark grey armoured suit, black cowl with pointed bat ears, bat symbol on chest, long black cape"),
        C(listOf("superman"), "Superman: blue suit, red cape, red and yellow S shield on chest, black hair with a curl, red boots"),
        C(listOf("iron man", "ironman", "tony stark"), "Iron Man: red and gold metal armour, glowing blue arc reactor in chest, glowing eye slits"),
        C(listOf("hulk"), "the Hulk: giant green-skinned muscular man, messy black hair, torn purple shorts, furious"),
        C(listOf("thanos"), "Thanos: huge purple-skinned titan with ridged chin, gold armour, golden Infinity Gauntlet with six coloured stones"),
        C(listOf("deadpool"), "Deadpool: red and black suit and mask with white eye patches, two katanas on his back"),
        C(listOf("wolverine"), "Wolverine: muscular man with pointed black hair and sideburns, three metal claws from each fist, yellow and blue suit or jeans and tank top"),
        C(listOf("kratos"), "Kratos from God of War: bald, ash-white skin, red tattoo over face and body, thick dark beard, Leviathan Axe, muscular"),
        C(listOf("master chief"), "Master Chief from Halo: green armour, gold reflective visor helmet"),
        C(listOf("minecraft steve", "steve from minecraft"), "Steve from Minecraft: blocky pixel character, brown hair, light-blue t-shirt, dark-blue trousers"),
        C(listOf("shrek"), "Shrek: big green ogre, trumpet-shaped ears, brown vest over cream shirt"),
        C(listOf("spongebob"), "SpongeBob SquarePants: yellow rectangular sea sponge with holes, big blue eyes, buck teeth, white shirt, red tie, brown square pants"),
        C(listOf("darth vader"), "Darth Vader: black armour, black helmet with angular face mask, black cape, red lightsaber")
    )

    private val compiled = all.map { c ->
        c to Regex("(?<![a-z])(" + c.names.joinToString("|") { Regex.escape(it) } + ")(?![a-z])", RegexOption.IGNORE_CASE)
    }

    /** Looks of every known character named in [text], joined; empty if none. */
    fun describe(text: String): String = compiled.filter { (_, rx) -> rx.containsMatchIn(text) }.joinToString("; ") { it.first.looks }

    /** A good prompt even without the planner: the request + the looks + an anime/key-visual style line. */
    fun enrich(request: String): String {
        val looks = describe(request)
        if (looks.isBlank()) return request
        return "$request. $looks. Accurate character design, official key visual style, dynamic pose, highly detailed, sharp focus, vibrant colours."
    }
}
