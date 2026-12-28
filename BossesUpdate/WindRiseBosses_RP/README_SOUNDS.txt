Custom Audio Instructions (WindRiseBosses)
==========================================
The plugin already plays pitched vanilla fallback sounds by default
(sounds.use-vanilla-fallback: true in plugins/WindRiseBosses/config.yml).

To add your own custom .ogg sound effects (mono, Ogg Vorbis):
  - assets/windrise/sounds/boss/silbon/whistle.ogg   -> windrise:boss.silbon.whistle
  - assets/windrise/sounds/boss/silbon/ambient.ogg   -> windrise:boss.silbon.ambient
  - assets/windrise/sounds/boss/krampus/chains.ogg   -> windrise:boss.krampus.chains
  - assets/windrise/sounds/boss/krampus/roar.ogg     -> windrise:boss.krampus.roar

Then re-run BuildBossPacks.java to repackage the ZIP/mcpack and get the new SHA-1!
