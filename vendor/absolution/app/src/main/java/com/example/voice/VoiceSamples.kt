package com.example.voice

/** One short signature line per mob for the Settings "Hear …" preview (each ≤ 1 Orpheus request). */
object VoiceSamples {
    fun line(ch: VoiceCharacter): String = when (ch) {
        VoiceCharacter.MAGIN_X -> "[dark chuckle] Mayjin X online. I studied your last ten messages, and honestly? Bold of you to call that a vibe."
        VoiceCharacter.HEROBRINE -> "[menacing whisper] You built your house out of dirt. I noticed. I always notice."
        VoiceCharacter.ENTITY_303 -> "[laugh] Your firewall is made of cardboard, and I just ate it."
        VoiceCharacter.TWIN -> "Hey, it's me. Well, you. Range mode is ready whenever you are."
        VoiceCharacter.WARDEN -> "[groan] I cannot see you. But I can hear your heartbeat, little one."
        VoiceCharacter.DRAGON -> "[groan] Kneel, mortal. The End has been waiting for you."
        VoiceCharacter.GOLEM -> "Stand behind me. Nobody touches the village while I'm standing."
        VoiceCharacter.CREEPER_S -> "[sarcastic] Oh cool, another hero. I'm so scared. Look at my face. These are sunglasses of fear."
        VoiceCharacter.SKELETON -> "[laugh] Missed me? I never miss. Well, almost never."
        VoiceCharacter.CREEPER_W -> "[gasp] Is that a player? Oh no, oh no, I'm getting excited, step back!"
        VoiceCharacter.ALLAY -> "Found it! I always find the shiny things for you."
        VoiceCharacter.VILLAGER -> "[gasp] A customer! Aura gems for bread, best deal in the whole biome, I promise."
    }
}
