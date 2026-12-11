# mobs3d headless harness

Runs `app/src/main/assets/mobs3d/mobs.js` in Node with the real `three.min.js` and a stubbed DOM/canvas
(no WebGL), on a fake clock. Checks:
- no auto-arrow on ordinary messages, and context-only trick shots;
- that every living-mob skit finishes on its own with finite transforms;
- sleep after 8 s of quiet, the heavy-backspace HRMMM, bubble parkour, and the sonic-boom/haptic cues;
- that the chaos level changes how often mobs act on their own;
- that grabbing and flinging a mob works.

    node tools/mobs3d-harness/test.js
