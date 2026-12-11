import os,re,glob,collections
root='/home/user/Manux/app/src/main/java/com/example/'
files={os.path.relpath(p,root):sum(1 for _ in open(p)) for p in glob.glob(root+'**/*.kt',recursive=True)}
M=[ # (engine, regex)
('Core',r'^(core/(AppCheckInit|FirestoreErrorHandler)|util/(NetworkMonitor|TimeUtils|OrientationLock|PipController|NotificationHelper)|engine/(EngineGraph|MaginVersion|Experimental|AbsoluteMagin)|MainActivity)'),
('Ops',r'^(core/telemetry/|ui/components/OwnerConsole)'),
('AbsoluteMagin',r'^(engine/(theme|anim|transition|text|studio|ui)/|ui/theme/|ui/components/(GlassComponents|NeonAnimeKit|NeonHudComponents|CyberHudComponents|EdgeToEdgeDialog|ChromeToastOverlay|DraggableCornerButton|FirstLaunchGuideOverlay|WallpaperContrast|NarutoShuriken|ProgressUi)|ui/screens/RecallHomeScreen|auth/NeonInkWelcomeOverlay)'),
('MAGIN-X',r'^(engine/maginx/|ai/|ui/components/(AiAssistantSheet|MaginAiPanels|MaginControlCards|MaginEmotionGauge|ProactiveBriefingCard)|ui/chat/(MaginReferee|VibeScanner|RoastMeter|MaginInstinct|MaginCheer|MaginFx))'),
('Chat',r'^(chat/|mesh/|ui/abs/|ui/screens/(MessagesScreen|DiscoverUsersScreen)|ui/chat/(ChatNeonKit|ChatMarkdown|ChatImpact|CheatCodes|CheatSheet|MediaSanitizer))'),
('Media',r'^(data/MemeFeed|ui/chat/(MemePickerSheet|ChatImages)|ui/components/(GoogleImageSearchSheet|AnimeCharacterSearchSheet|PinterestPreviewDialog|FullscreenVideoDialog|FloatingMiniPlayer|ArtistStudioOverlays)|ui/screens/YouTubeScreen|util/(VideoAspect|BitmapStudioUtils|MediaPersistence|WebViewSafety|WebSearchUtils))'),
('Memory',r'^(data/(RecallRepository|LocalVaultStore)|model/|ui/screens/(AddMemoryScreen|MemoriesScreen|SpacesScreen)|ui/components/(MemoryCard|MemoryDetailSheet|QuickCaptureBar|VaultSheets)|social/Vault|util/VaultBackupCodec)'),
('Planner',r'^(ui/screens/RemindersTimelineScreen|ui/components/(ReminderPickerDialog|DailyGoalComponents|DailyConsistencyCard|TaskTimerComponents)|util/AlarmSoundPlayer)'),
('Storage',r'^engine/storage/'),
('Voice',r'^(voice/)'),
('Sound',r'^(util/(MaginMusicEngine|ProceduralAmbientMixer)|ui/components/AmbientMixerDialog|ui/chat/MinecraftSounds)'),
('World',r'^(siege/|ui/chat/(MobStage|MobDirector|MobChatViews|MobContext|MobLogo|MinecraftFx|WorldDirector|GtaHud|SiegeHud|AuraLedger|ArBattle))'),
('Cinema',r'^(engine/plugins/|ui/cinema/|ui/chat/MaginCinema)'),
('Arcade & Social',r'^(social/(ArcadeCore|ChatGames|Lounge|Progress|SocialTokens|ShareCard|RealtimeRelay)|data/GamePixFeed|ui/components/(ArcadeDialog|ArcadeScreen|HangoutLounge|SocialCards|CodexData))'),
('Identity',r'^(auth/|ui/screens/AccountScreen|ui/components/(ProfileIdentitySheet|AccountProfileSheet))'),
('Settings',r'^(data/SettingsRepository|ui/components/SettingsSheet)'),
('(split across engines)',r'^ui/RecallViewModel'),
]
agg=collections.defaultdict(lambda:[0,0,[]]); un=[]
for f,n in sorted(files.items()):
    for e,rx in M:
        if re.search(rx,f): a=agg[e];a[0]+=1;a[1]+=n;a[2].append(f);break
    else: un.append((f,n))
tot=sum(files.values())
for e,_ in M: a=agg[e]; print(f"{e:24s}{a[0]:4d} files {a[1]:7d} lines")
print('UNASSIGNED',un); print('total',len(files),tot)
