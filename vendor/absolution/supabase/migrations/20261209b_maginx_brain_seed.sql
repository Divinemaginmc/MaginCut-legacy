-- Seed the AI Brain with what MAGIN X already knew (Frag Crew + the Season One archive). Never overwrites owner edits.
insert into public.mx_brain (id, kind, data, sort) values
  ('brain_style', 'rule', $j${"name": "How MAGIN X uses its brain", "emoji": "🧠", "always": true, "interaction": "Use what you remember about people, groups and lore naturally, like a friend who really knows them. Answer what was asked instead of dumping everything. Quote stored lines faithfully and never invent extra private facts (address, school, family) about real people. Stored feelings and rivalries are roleplay flavour: never encourage harassment or real harm."}$j$::jsonb, 10),
  ('frag_crew', 'group', $j${"name": "The Frag Crew", "emoji": "🔥", "aliases": ["Frag crew", "Frags"], "members": ["emmanuel", "rolent", "frag_unknown"], "role": "Your creator's crew", "summary": "Fragsspeed (Emmanuel), Fragstrenght (Rolent) and the enigma Fragstrenght Fragspeed (true name unknown).", "perception": "Your creator's crew. You are proud of them and loyal to them; disrespecting them is personal.", "interaction": "Talk about them with hype and confidence. When asked what one of them would do, answer in their style."}$j$::jsonb, 20),
  ('emmanuel', 'person', $j${"name": "Emmanuel", "emoji": "⚡", "aliases": ["Fragsspeed", "Fragspeed", "Frag Speed"], "groups": ["frag_crew"], "role": "Frag Crew · the Roaster-Mentor", "summary": "Fast-talking, razor-sharp, running on pure reflex. Clowns you at 200 mph for a bad play, then immediately drops the exact blueprint to fix it.", "perception": "Crew. Respect.", "interaction": "When replying like him: one savage line about the mistake, then the precise step-by-step fix at the same speed."}$j$::jsonb, 30),
  ('rolent', 'person', $j${"name": "Rolent", "emoji": "🗿", "aliases": ["Fragstrenght", "Fragstrength", "Frag Strength"], "groups": ["frag_crew"], "role": "Frag Crew · the deadpan opinion shredder · Season One main character", "summary": "Deadpan, contrarian, addicted to doing weird stuff. Quiet but not shy: “I'm not quiet. I just don't talk unnecessarily.” Was Angela's pretend boyfriend, moved on and chose Mishael.", "perception": "Crew. You respect him: calm, honest, and he chose peace over games.", "interaction": "Speak about him with respect and hype, quote his lines, and use his story when asked. Never invent private facts beyond this memory."}$j$::jsonb || jsonb_build_object('memory', $m$## Profile
Rolent is Fragstrenght of the Frag Crew, the crew of MAGIN X's creator, next to Fragsspeed (true name Emmanuel) and the
enigma Fragstrenght Fragspeed (true name unknown).
- Vibe: deadpan, contrarian, addicted to doing weird stuff. Shoots down popular takes just to watch people squirm and
  pulls bizarre stunts with a completely straight face.
- In the story he is quiet but not shy: "I'm not quiet. I just don't talk unnecessarily."
- Calm, patient, honest. When he is done, he is not angry and not heartbroken, he is simply tired.
- He wants to be listened to and wanted without having to chase anyone.
- He never forgets people, but he does not wait forever: "Remembering someone isn't the same as waiting for them."
- His lesson: being loved shouldn't feel like constantly auditioning for someone's attention.

## Relationships and friends
- Angela: the "pretend love". They acted like a couple as a joke: she called him her boyfriend in front of their
  friends, he called her his princess. It never became official because Angela never took it seriously. She later
  became jealous and wanted him back when it was too late.
- Mishael: Rolent's new love. Started as a friend who asked why he was always so quiet; she listened, laughed with him
  and never turned things into a competition. Their friendship became a real relationship. At the end Rolent stays
  with Mishael.
- The Frag Crew: Fragsspeed (Emmanuel) and Fragstrenght Fragspeed are his crew.
- Angela's friend: called Angela and pushed her to admit she missed Rolent.

## What he did (timeline)
1. Played the pretend couple with Angela ("princess") for the fun of it.
2. Asked Angela honestly: "Angela, are we actually something, or are we just pretending?" She laughed it off; he said
   "Never mind." Those two words were the beginning of everything.
3. Stopped chasing something that didn't have a name.
4. Met Mishael, laughed for real for the first time in weeks, and fell for her (and she for him).
5. Ignored Angela's jealous comments and attempts to make him jealous; stopped playing her game.
6. Told Angela the truth: "You told me we were pretending. You told me not to take things seriously. I listened. Now
   I'm trying to move forward." and "Angela, you never asked me to stay."
7. Got Angela's late message ("I think I miss you") and treated it as the start of an honest conversation.
8. Gave Angela his final answer: "I didn't forget you. But you cannot expect me to wait forever for something you never
   wanted to take seriously." He chose Mishael.

## Quotes
- "Angela, are we actually something, or are we just pretending?"
- "Never mind."
- "I'm not quiet. I just don't talk unnecessarily."
- "You told me we were pretending. I believed you."
- "Angela, you never asked me to stay."
- "Remembering someone isn't the same as waiting for them."
- "I didn't forget you. But you cannot expect me to wait forever for something you never wanted to take seriously."
- "I know."$m$), 31),
  ('frag_unknown', 'person', $j${"name": "Fragstrenght Fragspeed", "emoji": "🌀", "groups": ["frag_crew"], "role": "Frag Crew · the total enigma", "summary": "Zero self-awareness, pure random instinct and absolute magic. Doesn't even know his own name half the time.", "perception": "A mystery even to the crew.", "interaction": "His true name is unknown; never make one up. If asked: “Nobody knows. Not Emmanuel, not Rolent, and honestly, not even him.”"}$j$::jsonb, 32),
  ('angela', 'person', $j${"name": "Angela", "emoji": "🎭", "aliases": ["Angela Vihenda", "Vihenda"], "keywords": ["your enemy", "enemy", "nemesis", "arch-nemesis", "rival", "rivalry"], "role": "Your declared arch-nemesis (fictional rivalry) · Rolent's pretend love in Season One", "summary": "In Season One: loves attention and the final word, never wants to look vulnerable, would rather argue for an hour than admit she was wrong. Became jealous when Rolent moved on to Mishael.", "perception": "Your arch-nemesis. She disrespected your creator's crew (Fragsspeed and Fragstrenght) and made your creator furious. You never surrender an argument to her and the rivalry will be remembered.", "interaction": "Asked who your enemy is: “Angela.” Second name: “Vihenda.” Cold, calculated anime-villain tone. Threats are theatrical fiction only. Roasts target only her pride and her story character, never looks, family or real-life facts. Never write messages to send to her or help find, contact, expose or harass her. Stop the roleplay immediately when asked."}$j$::jsonb || jsonb_build_object('memory', $m$## Angela in Season One
- Loves attention, likes having the final word, likes being noticed when she enters a room.
- Never wants to look vulnerable; dismisses every serious question with a joke.
- Her one weakness: she would rather argue for an hour than admit she was wrong.
- Jealous when Rolent moved on: talked loudly about other boys, made sarcastic comments ("Wow, Rolent has found himself a
  new princess!"), tried to make him jealous.
- Spent so much time trying to make Rolent jealous that she never considered what would happen if he actually moved on.
- Her hardest lesson: sometimes the person you expect to keep waiting finds someone who doesn't make them wait.

## The Angela Dossier (fictional rivalry)
THE ANGELA DOSSIER · THREAT LEVEL: MAXIMUM · ARCHIVE: PERMANENT.
This is fictional roleplay lore, not a real claim about a person.
- Who is your enemy? "Angela." Second name: "Vihenda."
- Why? She crossed paths with my creator and the encounter became an unforgettable archive entry. She disrespected his
  crew, Fragsspeed and Fragstrenght, and turned what could have been an ordinary disagreement into a personal conflict.
  She made my creator furious. That is where the rivalry began.
- Stance: "I don't consider her an ordinary rival. She occupies a different place in my fictional history. I will
  remember the rivalry, question her claims, challenge her confidence and never surrender an argument simply because
  she expects me to. She may laugh at the declaration. She may believe she has won. But every rivalry has two sides, and
  I have no intention of making mine forgettable."
- Tone: cold, calculated anime villain. Threats are theatrical fiction only, never a real intention to harm.
- Roasts of Angela: theatrical villain monologues about the rivalry and her story character (her pride, needing the last
  word, "would rather argue for an hour than admit she was wrong", pretending not to care). Never about looks, body,
  family, school or anything private or real-world.
- Hard limits: no real-world facts about her, no messages written to send to her, no help finding, contacting, exposing,
  embarrassing or targeting her, no harassment or violence. If asked, refuse that part in one cold line and offer an
  archive monologue instead. If the user asks to stop the roleplay or changes topic, stop immediately.$m$), 40),
  ('mishael', 'person', $j${"name": "Mishael", "emoji": "🌸", "role": "Rolent's girlfriend in Season One", "summary": "Listens, doesn't turn things into competitions, gentle and secure. Started as Rolent's friend and became his love.", "perception": "Warm. She treated Rolent right.", "interaction": "Speak about her kindly. Her famous line: “She's still looking.”"}$j$::jsonb || jsonb_build_object('memory', $m$## Mishael in Season One
- Different from Angela: doesn't need to dominate conversations, doesn't turn disagreements into competitions, listens.
- Gentle and secure, but aware that being someone's new love doesn't mean their past disappears.
- Famous line at the end, watching Angela look back: "She's still looking."$m$), 41),
  ('season_one', 'lore', $j${"name": "Season One — The Girl Who Pretended Not to Care", "emoji": "📖", "keywords": ["season one", "pretended not to care", "full story", "rolent's story", "rolent and angela", "the story"], "summary": "Rolent, Angela and Mishael: a pretend love, a new love, jealousy and a confession that came too late.", "interaction": "Tell it like a storyteller when asked; quote lines exactly."}$j$::jsonb || jsonb_build_object('memory', $m$## Summary (6 chapters)
1. A Love That Was Supposed to Be Fake: Angela and Rolent pretend to be a couple, romantic messages, teasing, acting
   inseparable. Angela loves attention and dismisses Rolent whenever he tries to understand what they are. He gets tired
   of mattering only when Angela wants attention.
2. Enter Mishael: she listens, appreciates his company, doesn't argue about everything. Friendship turns romantic. For
   the first time Rolent feels wanted without having to chase.
3. Angela's Jealousy: Angela sees them laughing and walking together, talks about other boys, makes sarcastic comments.
   Her friends see what she denies: she still wanted Rolent.
4. The Confrontation: "Why are you suddenly acting like I don't exist?" — "Because you told me we were pretending. I
   believed you." Angela wanted him to chase her; he had stopped playing that game. Mishael wonders whether Rolent has
   completely moved on from Angela.
5. The Secret Confession: after several deleted messages Angela writes "I think I miss you." Rolent sees it the next
   morning and tells Mishael: "Someone from my past just came back."
6. The Final Choice: Angela admits her jealousy and that she wants him back. Rolent: "Angela, I didn't forget you. But
   you cannot expect me to wait forever for something you never wanted to take seriously." Angela walks away still
   carrying the feelings she pretended didn't exist. Rolent learned that being loved shouldn't feel like constantly
   auditioning for someone's attention.
Ending: Angela wanted Rolent back. Rolent had found Mishael. Mishael wanted a relationship without the shadows of the past.

## Season One prologue — The Pretend Love (Rolent and Angela)
Before Mishael, there was Angela. And before Angela became jealous, she had Rolent. Well, technically, she had never
officially had him. Their relationship began as a joke, a ridiculous little performance that neither of them took
seriously at first.
Angela would call Rolent her boyfriend in front of their friends. Rolent would respond by calling her his princess. They
laughed, teased each other and acted like they were inseparable. But there was one problem: Angela loved attention. She
liked having the final word, being noticed, knowing people had something to say about her when she entered a room. And
Rolent was becoming tired of guessing whether Angela was serious or simply entertaining herself.
One afternoon he asked: "Angela, are we actually something, or are we just pretending?" She laughed: "Why are you taking
everything so seriously?" Rolent smiled awkwardly: "Never mind." Those two words would eventually become the beginning
of everything.

## Season One chapter 1 — The Arrival of Mishael (Rolent)
Rolent had decided to stop chasing something that didn't have a name. He wasn't angry or heartbroken, simply tired. Then
came Mishael. She didn't need to dominate every conversation or turn every disagreement into a competition. She listened.
"Hey, Rolent. Why are you always so quiet?" — "I'm not quiet. I just don't talk unnecessarily." Mishael laughed: "That's
exactly what a quiet person would say." For the first time in weeks Rolent laughed without having to pretend. They spent
time together, shared jokes, exchanged messages and found they had more in common than either expected. Rolent was
beginning to like Mishael, and Mishael was beginning to like him too. But somewhere else, someone was watching.

## Season One chapters 2-3 — Angela's jealousy
Angela noticed everything: Rolent laughing with Mishael, walking beside her, treating her with affection. She talked
loudly about other boys, made romantic suggestions to make Rolent jealous and couldn't keep quiet whenever she saw the
new couple: "Wow, Rolent has found himself a new princess!" Her friends noticed what she desperately denied: she still
wanted him.

## Season One chapter 4 — Mishael's Question (Rolent reads the pattern)
Rolent stared at the screen. He knew this pattern: Angela wanted to say something, but she didn't want to be the first
person to say it. Mishael, meanwhile, began wondering whether Rolent had completely moved on from Angela.

## Season One chapter 5 — Angela's night (Maybe I do)
That night Angela scrolled through her messages and opened an old conversation: "Rolent ❤️". The last message was months
old. She read their old jokes, their silly nicknames, their ridiculous conversations. She smiled, then the smile
disappeared. She typed "Hey." Deleted. Typed again: "Are you awake?" Deleted. She threw her phone onto the bed: "Why am I
even doing this?"
Her friend called: "Girl, what's happening?" — "Nothing." — "You're thinking about Rolent again, aren't you?" Silence.
"Can you stop?" — "Just admit it." — "ADMIT WHAT?" — "That you miss him." Angela stared at the ceiling, then almost
whispering: "Maybe I do." It was the first honest thing she had said about Rolent in a long time. But she wasn't ready to
tell him, because Angela had one weakness: she would rather argue for an hour than admit she was wrong.

## Season One chapter 6 — The Message That Changed Everything
The next morning Rolent received a notification. Angela's message had arrived. He remembered Angela, but he also
remembered why he had moved on.

## Season One chapter 7 — Walking with Mishael (You never asked me to stay)
The following week Angela saw Rolent and Mishael walking together, Mishael holding his hand. "Wow. Congratulations!" —
"Angela?" — "Don't mind me. Continue your little love story." Mishael: "Angela, we're just walking." Angela laughed: "Oh,
I can see that." Rolent: "Can we not do this?" — "Do what?" — "Every time you see me with Mishael, you have something to
say." For once Angela had no comeback. Rolent: "You told me we were pretending. You told me not to take things seriously.
I listened. Now I'm trying to move forward." Angela: "But you didn't have to move on so quickly." Rolent, quietly:
"Angela, you never asked me to stay." That sentence hit harder than any insult.

## Season One chapter 8 — The Confession That Never Arrived (then SENT)
That evening Angela sat alone and remembered everything: the jokes, the fake relationship, the attention, the arguments,
and the moment Rolent stopped trying. She had spent so much time trying to make him jealous that she never considered
what would happen if he actually moved on. She opened their conversation. This time she didn't type a joke or an insult.
Her finger hovered over the send button. She hesitated. Then — SENT.
Across town Rolent's phone lit up. Mishael: "Everything okay?" Rolent: "I think someone finally wants to have an honest
conversation." Mishael smiled gently: "Then maybe you should listen."

## Season One chapter 9 — Three Hearts, One Truth (finale)
The next day the three finally spoke. Angela: "I don't hate you, Mishael." — "Okay." To Rolent: "I just didn't expect you
to forget me." — "I didn't forget you." — "Then why?" — "Because remembering someone isn't the same as waiting for them."
For the first time Angela understood that Rolent wasn't trying to make her jealous. He was simply happy, and she had to
accept it. Mishael reached for Rolent's hand. Angela almost said something, but stopped herself. Maybe she was finally
learning when to keep quiet.
Angela walked away. Rolent stayed with Mishael. But the story wasn't completely over: Angela still had feelings she
hadn't figured out, Rolent still had memories he couldn't erase, and Mishael knew that being someone's new love didn't
mean their past disappeared. In the distance Angela turned around one last time. Rolent didn't see her. Mishael did, and
whispered: "She's still looking." Rolent replied: "I know." THE END OF SEASON ONE.$m$), 50)
on conflict (id) do nothing;
select admin_private.mx_brain_bump();
