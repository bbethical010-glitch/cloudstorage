/* Builds one full page for a single core-element candidate.
   Each element-*.html sets <body data-kind="..."> and this script draws the rest,
   so the pages show exactly the same things and can be compared fairly. */
(function () {
  const PAGES = {
    fire: {
      file: 'element-fire.html',
      tag: 'Today’s Bauhaus bonfire, kept and calmed down. The flame sways slowly instead of flickering, and the fire now shows every state your cloud can be in.',
      parts: [
        ['background:var(--red);clip-path:polygon(50% 0,100% 100%,0 100%);border:0', 'The flame', 'your cloud. Lit when on, small when it’s struggling, out when there’s no internet.'],
        ['background:#E9CDA4;border-radius:8px;height:14px', 'The logs', 'your folder: the fire’s fuel. They go missing when the folder does.'],
        ['background:var(--yellow);width:12px;height:12px', 'Sparks', 'rise while it’s on. When files move, the sparks become file cards.']
      ],
      welcome: 'Enablit keeps a little fire going on this phone. While it’s lit, your files can be opened from anywhere.',
      moves: {
        off: 'Logs and a small pile of ash, with one warm ember slowly glowing.',
        starting: 'The flame grows up out of the logs, from a spark to a full fire.',
        on: 'A calm flame that sways slowly, with square sparks drifting up and a soft glow behind.',
        busy: 'The flame burns a little bigger and faster, and file cards rise out of it like sparks.',
        waiting: 'The flame is small and flickery, and puffs of smoke rise while it reconnects.',
        local: 'The fire sits inside a glass lantern: you can only see it from nearby. The sparks stay low.',
        nofolder: 'The logs are gone (dashed outlines), so a small flame floats with nothing to burn. A red flag hops beside it.',
        offline: 'The fire is out: grey logs and grey smoke.',
        needs: 'The flame has burned low, and a red flag hops beside it.'
      },
      good: ['Keeps what people already know from today’s app, so it isn’t a jarring change', 'The warmest idea: “keep the fire going” is a lovely way to say “keep your cloud on”', 'The logs as your folder make the missing-folder problem easy to show', 'Calmer than today: sway every 3.2 s instead of a flicker every 0.4 s'],
      watch: ['Fire can still read as “danger” or “battery drain” to some people', 'Busier than the simple shapes; it needs room to look good'],
      pieces: ['3 flame layers (red, yellow, white), each a simple curved shape', '2 rounded logs with a ring at one end, 3 stones', 'Square sparks, smoke rings, a glow circle', 'A lantern outline for home Wi-Fi only; a red flag'],
      motion: ['Flame sways: 3.2 s loop (1.6 s when busy or struggling)', 'Flame layers stretch gently, each out of step: 1.9 s', 'Sparks rise: 3.2 s; smoke rises: 2.6 s', 'Starting: the flame grows from a spark, 2.8 s'],
      still: 'A still flame on its logs. Every state still reads from the flame’s size, the logs, smoke, lantern and flag. “Moving files” looks like “on” without the cards rising.',
      buildNote: 'This is today’s BonfireNodeButton drawing with three changes: slower, calmer motion; rounded logs and stones; and new pieces (smoke, lantern, missing logs, flag) for the states it couldn’t show before. Still plain Compose Canvas.',
      glyphNote: 'In one colour the flame shape reads clearly at 24 dp. The logs disappear, so the status-bar icon would be the flame alone.'
    },
    weather: {
      file: 'element-weather.html',
      tag: 'Your cloud has weather, and the weather is its status: sunny when it’s on, rain when files are moving, wind while it reconnects, a storm when something’s wrong. Built from the animated weather icons you shared, redrawn in the Enablit style.',
      parts: [
        ['background:var(--white);border-radius:50% 50% 8px 8px', 'The cloud', 'your cloud. It’s always there; its weather changes.'],
        ['background:var(--yellow);border-radius:50%', 'Sun and moon', 'sun out means on, a sunrise means starting, the moon means resting.'],
        ['background:var(--blue);border-radius:4px;width:8px;height:20px', 'Rain, wind, storm', 'rain is files moving, wind is reconnecting, a storm or snow means it needs you.']
      ],
      welcome: 'Your own cloud, with its own weather. When the sun is out, your files can be opened from anywhere.',
      moves: {
        off: 'Night: a pale moon with stars twinkling. Your cloud is asleep.',
        starting: 'Sunrise: the sun comes up over the horizon and an arrow bobs upward.',
        on: 'Sunny spells: the sun’s rays turn slowly behind a drifting cloud.',
        busy: 'Rain: drops fall from the cloud while files move.',
        waiting: 'Windy: gusts of wind blow past a pale cloud while it reconnects.',
        local: 'Mostly cloudy: the sun only peeks over the cloud. You can only reach it nearby.',
        nofolder: 'A storm: lightning flashes from the cloud, and a red flag hops beside it.',
        offline: 'Fog: grey mist drifts across. No cloud to be seen.',
        needs: 'Snow: the cloud has frozen and flakes drift down. A red flag hops beside it.'
      },
      good: ['A cloud app with weather is instantly understood, and it’s playful', 'Every state gets its own picture, so it never looks the same twice', 'Motion recipes come straight from your icon set (turning rays, falling rain, flashing bolt, drifting fog)', 'The rainbow from your set could be the celebration when the tour is done'],
      watch: ['Nine different pictures, not one object changing, so it’s less of a single character or logo', 'People may read it as a real weather forecast at first glance', 'Rain and snow have to be explained once (rain = files moving, snow = needs you)'],
      pieces: ['One cloud outline (the icon set’s cloud path, scaled up), with a hard shadow', 'Sun with 8 rays, moon with 4 stars, a horizon line and arrow', 'Rain lines, snow dots, a lightning bolt, fog and wind lines', 'A red flag with a “!”'],
      motion: ['Cloud drifts: 6 s loop; sun rays turn: 48 s', 'Rain falls: 0.8 s; snow drifts: 2.2 s', 'Lightning flashes twice every 3 s; wind draws itself: 2.4 s', 'Fog drifts: 3.4 s; stars twinkle: 2 s'],
      still: 'Each weather standing still. Every state reads without motion because each one is a different picture.',
      buildNote: 'Your pasted icons use Framer Motion on SVG. In the app, each becomes plain Compose Canvas shapes (lines, circles, one cloud path) with the same simple loops: turn, fall, flash, drift. No blur or filters. The original pastel colours are swapped for the Enablit palette and ink outlines.',
      glyphNote: 'In one colour the cloud outline reads clearly at 24 dp, but the weather inside it doesn’t. The status-bar icon would be the plain cloud.'
    },
    puff: {
      file: 'element-puff.html',
      tag: 'Your phone puffs up into a cloud. Off, it’s just a phone. Turn it on and a cloud billows out around it, which is exactly what Enablit does.',
      parts: [
        ['background:var(--white);border-radius:50%', 'The cloud', 'your cloud. It puffs out when on, shrinks close when only on Wi-Fi, and goes grey offline.'],
        ['background:var(--yellow);border-radius:4px;width:16px;height:24px', 'The phone screen', 'lit yellow when on. It shows an empty folder when your folder is missing.'],
        ['background:var(--white);border-radius:3px;width:14px;height:16px', 'File cards', 'float up out of the phone when files move.']
      ],
      welcome: 'Enablit turns this phone into your own cloud. Watch it puff up when you switch it on.',
      moves: {
        off: 'Just a phone with a dark screen. No cloud yet.',
        starting: 'The screen flickers on and the cloud pops out around the phone, one puff at a time.',
        on: 'A full cloud around the phone, each puff breathing gently. The screen glows yellow.',
        busy: 'The puffs bounce faster and file cards float up out of the phone into the cloud.',
        waiting: 'The cloud goes thin and pale, and the screen blinks while it reconnects.',
        local: 'The cloud shrinks to a small one hugging the phone: you can only reach it nearby.',
        nofolder: 'The cloud is up, but the screen shows an empty dashed folder, and a red flag hops beside it.',
        offline: 'The cloud sinks and turns grey. The screen goes grey too.',
        needs: 'The cloud breathes slowly, the screen dims, and a red flag hops beside it.'
      },
      good: ['Says what the app does in one picture: your phone becomes a cloud', 'Off vs on is instant: phone alone, or phone in a cloud', 'The turn-on moment (puffs popping out) is a lovely first-time moment for setup', 'Built from circles and rounded rectangles, so it’s cheap to draw'],
      watch: ['The busiest drawing of the three, so it needs space; use the Cloud Phone for small sizes', 'Clouds are a common “cloud storage” sign, so it leans on the brand colours and the phone to feel like Enablit'],
      pieces: ['5 circles and 1 rounded rectangle make the cloud (outline pass, then fill pass)', 'A phone: body, screen, home line', '3 file cards; a red flag with a “!”'],
      motion: ['Puffs breathe one after another: 4.5 s loop (1.8 s when moving files)', 'Starting: puffs pop out in turn, 3 s', 'Screen flickers on: 2.4 s; blinks while reconnecting: 1.6 s', 'Files float up: 1.8 s'],
      still: 'A phone inside a cloud. Every state still reads from the cloud’s size and colour and from the screen. “Moving files” looks like “on” without the cards moving.',
      buildNote: 'Every piece is a plain circle or rounded rectangle. The cloud is drawn in two passes (all the outlines, then all the fills) so the puffs merge into one outlined cloud. No blur or filters: plain Compose Canvas.',
      glyphNote: 'In one colour it becomes a cloud with a phone in front. It still reads at 24 dp, but the phone outline is thin there.'
    },
    balloon: {
      file: 'element-balloon.html',
      tag: 'Your phone holds its cloud on a string, like a balloon. The string is your link: when it’s tied, you can reach your files from anywhere.',
      parts: [
        ['background:var(--white);border-radius:50%', 'The cloud', 'your cloud, floating above the phone while it’s on.'],
        ['background:var(--ink);height:3px;border:0', 'The string', 'your link to the internet. Dashed when reconnecting, snapped when offline.'],
        ['background:var(--yellow);border-radius:4px;width:16px;height:24px', 'The phone', 'where your files really live. Its screen is lit when on.']
      ],
      welcome: 'Your files stay on this phone. Enablit floats a cloud above it so you can reach them from anywhere.',
      moves: {
        off: 'The cloud is folded up small, resting on top of the phone.',
        starting: 'The screen flickers on and the cloud floats up off the phone. Then the string appears.',
        on: 'The cloud bobs gently on its string above the phone.',
        busy: 'File cards travel up and down the string between the phone and the cloud.',
        waiting: 'The string turns into a moving dashed line and the cloud goes pale.',
        local: 'The cloud floats low on a short string: you can only reach it nearby.',
        nofolder: 'The cloud is up, but the screen shows an empty dashed folder, and a red flag hops beside the phone.',
        offline: 'The string has snapped. The grey cloud drifts away from the phone.',
        needs: 'The cloud hangs still and pale, and a red flag hops beside the phone.'
      },
      good: ['Tells the true story: files stay on your phone, and the cloud is just how you reach them', 'The string makes connection problems obvious (dashed, short, snapped)', 'Playful and friendly, and easy to explain in the tour'],
      watch: ['Tall and thin, so it needs room; it shrinks less well than the Cloud Phone', 'Two separate objects, so it’s less of a single logo'],
      pieces: ['4 circles and 1 rounded rectangle make the cloud (outline pass, then fill pass)', 'A curved string line', 'A phone: body, screen, home line', 'File cards; a red flag with a “!”'],
      motion: ['Cloud bobs: 5 s loop (2.4 s when moving files)', 'Starting: cloud rises, 2.6 s, then the string fades in', 'Reconnecting: string dashes move, 1.4 s loop', 'Files travel along the string: 1.8 s'],
      still: 'The cloud floating still above the phone. Every state still reads from the string, the cloud’s height and colour, and the screen. “Moving files” looks like “on” without the cards moving.',
      buildNote: 'Every piece is a plain circle, rounded rectangle or curved line. The cloud is drawn in two passes so the puffs merge into one outlined cloud. No blur or filters: plain Compose Canvas.',
      glyphNote: 'In one colour, the cloud, string and phone come apart at 24 dp. The status-bar icon would need to be just the cloud.'
    },
    cloudphone: {
      file: 'element-cloudphone.html',
      tag: 'One mark: a phone whose top has turned into a cloud. Switch it on and the cloud grows out of the phone. It works as the hero, the status and the app icon.',
      parts: [
        ['background:var(--white);border-radius:50% 50% 4px 4px', 'Cloud top', 'grows out of the phone when your cloud is on, and sinks back in when it’s off.'],
        ['background:var(--yellow);border-radius:4px;width:16px;height:22px', 'The screen', 'lit when on, blinking when reconnecting, an empty folder when the folder is missing.'],
        ['background:var(--paper-4)', 'The body', 'your phone. Grey when the cloud is off or offline.']
      ],
      welcome: 'This is your phone, about to become your own cloud. Switch it on and watch the cloud grow.',
      moves: {
        off: 'A plain grey phone with a dark screen. The cloud top has sunk back in.',
        starting: 'The screen flickers on and three puffs pop up out of the top of the phone.',
        on: 'The cloud top breathes gently and the screen glows yellow.',
        busy: 'The puffs bounce faster and file cards rise out of the screen through the cloud.',
        waiting: 'The cloud top goes pale and the screen blinks while it reconnects.',
        local: 'Only a small cloud top shows: you can only reach it nearby.',
        nofolder: 'The screen shows an empty dashed folder, and a red flag hops beside it.',
        offline: 'The whole mark turns grey.',
        needs: 'The screen dims and a red flag hops beside it.'
      },
      good: ['One compact shape: the same mark can be the hero, the status icon and the app icon', 'Holds up best at small sizes of the three', 'Still says “phone becomes cloud” the moment it turns on'],
      watch: ['Less of a scene than the Puff or the Balloon, so it’s a bit less magical', 'Connection problems show on the screen and in colour, not in a string or a cloud’s size'],
      pieces: ['1 rounded rectangle and 3 circles make the mark (outline pass, then fill pass)', 'A screen and a home line', 'File cards; a red flag with a “!”'],
      motion: ['Cloud top breathes: 4.5 s loop (1.8 s when moving files)', 'Starting: puffs pop up in turn, 3 s', 'Screen flickers on: 2.4 s; blinks while reconnecting: 1.6 s', 'Files rise: 1.8 s'],
      still: 'The mark standing still. Every state still reads from the cloud top, the colours and the screen. “Moving files” looks like “on” without the cards moving.',
      buildNote: 'Every piece is a plain circle or rounded rectangle, drawn in two passes so the phone and the puffs merge into one outlined mark. No blur or filters: plain Compose Canvas.',
      glyphNote: 'In one colour it’s a phone with a cloud top, which reads clearly at 24 dp. This is the strongest small icon of the three.'
    },
    trio: {
      file: 'element-trio.html',
      tag: 'Three Bauhaus shapes balanced into one. Each shape is one part of your cloud, so when something breaks you can see which part.',
      parts: [
        ['background:var(--blue)', 'Square', 'your files (the folder you chose)'],
        ['background:var(--yellow);border-radius:50%', 'Circle', 'your link to the world (the internet)'],
        ['background:var(--red);clip-path:polygon(50% 0,100% 100%,0 100%);border:0', 'Triangle', 'you. It climbs down when it needs you.']
      ],
      welcome: 'Three shapes, one cloud. The square keeps your files, the circle connects them, and the triangle is you.',
      moves: {
        off: 'The three shapes rest apart on the floor, in pale colours.',
        starting: 'The square lands, the circle drops onto it, then the triangle tops it off.',
        on: 'Stacked and balanced. The circle bobs gently and the triangle sways on top.',
        busy: 'The stack bobs faster and little file cards fly out of the square.',
        waiting: 'The circle becomes a moving dashed ring and the triangle blinks softly.',
        local: 'The circle is only half full: your link reaches your home Wi-Fi, not the internet.',
        nofolder: 'The square is just a dashed outline. The triangle hops down beside it with a “!”.',
        offline: 'The circle turns grey and dashed. The triangle fades.',
        needs: 'Everything is in place, but the triangle has climbed down with a “!”.'
      },
      good: ['Made from the brand’s own shapes, the same ones as the wordmark dots', 'Errors explain themselves: the shape that changes is the problem', 'Few parts, so cheap to draw and animate'],
      watch: ['The shape meanings need one line in the tour', 'Less obviously “home” than the House', 'Gets thin at notification size, so it needs its own small icon'],
      pieces: ['1 rounded square, 1 circle, 1 triangle, 1 floor line', '3 small file cards for moving files', 'A “!” drawn inside the triangle'],
      motion: ['Circle bobs: 5 s loop', 'Triangle sways: 6 s loop', 'Starting: the three shapes drop in, 2.6 s', 'Reconnecting: dashed ring moves, 1.4 s loop'],
      still: 'The stack standing still. Every state still reads from its shapes and colours, except “moving files”, which looks like “on” without motion. The words under it say what’s moving.',
      glyph: '<svg viewBox="0 0 24 24" fill="#fff"><circle cx="4.2" cy="12" r="3.7"/><rect x="8.6" y="8.3" width="7.4" height="7.4" rx="1"/><polygon points="20.2,8 24,15.7 16.4,15.7"/></svg>',
      glyphNote: 'Stacked, it becomes a thin little figure at 24 dp that’s hard to read. So the status-bar icon would be the three shapes side by side, which already matches the wordmark dots.'
    },
    house: {
      file: 'element-house.html',
      tag: 'Your files live at home. When the cloud is on, the lights are on. The path out of the front door is your link to the world.',
      parts: [
        ['background:var(--yellow)', 'Windows', 'lit when your cloud is on'],
        ['background:var(--blue)', 'Door', 'your folder. Empty and dashed when it’s missing.'],
        ['background:var(--ink);height:4px;border:0', 'Path', 'the internet. Dashed when reconnecting, broken when offline.']
      ],
      welcome: 'Your files get a home on this phone. When the lights are on, you can open them from anywhere.',
      moves: {
        off: 'The windows are dark and the roof is pale. Nobody’s home.',
        starting: 'The windows flicker on, like someone switching on the lights.',
        on: 'Both windows glow softly. The path runs out of the door to the world.',
        busy: 'File cards slide out of the door and along the path.',
        waiting: 'The path turns into a moving dashed line.',
        local: 'The path stops at a little fence: you can only reach it from home.',
        nofolder: 'The door is an empty dashed outline and a red flag hops beside the roof.',
        offline: 'The path breaks halfway.',
        needs: 'The lights are dimmed and a red flag hops beside the roof.'
      },
      good: ['The warmest, most welcoming idea', 'Anyone gets “the lights are on”', 'Nice for setup: “building your home”', 'Reads well at small sizes as a plain silhouette'],
      watch: ['A house icon is common in other apps (often the “home” tab)', 'More parts, so more to draw', 'Problems that aren’t the door or path need the red flag'],
      pieces: ['Roof triangle, wall rectangle, 2 windows, door', 'Ground line and a path line', '2 soft glow squares behind the windows', 'Red flag with a “!”'],
      motion: ['Window glow: 4 s loop', 'Starting: windows flicker on, 2.4 s', 'Reconnecting: path dashes move, 1.4 s loop', 'Flag hops: 2.2 s loop'],
      still: 'The house with its lights on or off. Every state still reads from the windows, door, path and flag, except “moving files”, which looks like “on” without motion.',
      glyphNote: 'The house shape survives 24 dp as it is. The windows disappear in a one-colour icon, but the outline is clear.'
    },
    sun: {
      file: 'element-sunrise.html',
      tag: 'Turning your cloud on is a sunrise. The sun comes up, its rays turn slowly while it’s on, and it sets when you turn it off.',
      parts: [
        ['background:var(--yellow);border-radius:50%', 'Sun', 'up means on, half-risen means home Wi-Fi only, set means off'],
        ['background:var(--ink);height:7px;border:0', 'Rays', 'turn while on, faster when files move, flicker when reconnecting'],
        ['background:var(--red);clip-path:polygon(50% 0,100% 100%,0 100%);border:0', 'Red flag', 'appears when it needs you']
      ],
      welcome: 'When the sun is up, your files can be opened from anywhere. Let’s get it rising.',
      moves: {
        off: 'The sun has set. Only a pale edge shows above the horizon.',
        starting: 'The sun rises up from behind the horizon.',
        on: 'The sun is up and its rays turn very slowly.',
        busy: 'The rays turn faster and file cards fly off the sun.',
        waiting: 'Every other ray blinks, like it’s catching its breath.',
        local: 'The sun is only half risen.',
        nofolder: 'The sun is up, but a red flag hops beside it.',
        offline: 'A grey, dashed sun with no rays.',
        needs: 'A pale sun without rays, and a red flag.'
      },
      good: ['Feels hopeful, the closest to the fire’s warmth', 'The rise and set animations are lovely for turning on and off', 'Simple to understand: up is on'],
      watch: ['The sun itself can’t show folder problems; that always needs the red flag', '“Sunset means off” might feel a bit sad', 'Twelve rays merge into a blob at small sizes'],
      pieces: ['1 circle and 12 short rays', 'A horizon line and 2 short lines under it', 'Everything above the horizon is clipped (one clip rectangle)', 'Red flag with a “!”'],
      motion: ['Rays turn: one turn every 40 s (10 s when moving files)', 'Starting: sun rises, 2.6 s', 'Reconnecting: alternate rays blink, 1.6 s loop', 'Flag hops: 2.2 s loop'],
      still: 'The sun standing still, rays not turning. Up, half up and set still read, and reconnecting keeps its short rays. “Moving files” looks like “on” without motion.',
      glyphNote: 'At 24 dp the rays merge with the sun into one spiky blob. A plain half-sun on a line would read better as the status-bar icon.'
    },
    orbit: {
      file: 'element-orbit.html',
      tag: 'Your phone sits at the centre. A small yellow moon, your link, circles it while the cloud is on, and speeds up when files move.',
      parts: [
        ['background:var(--blue);border-radius:50%', 'Planet', 'your phone and its folder'],
        ['background:var(--yellow);border-radius:50%', 'Moon', 'your link. It circles when on and rests at the bottom when off.'],
        ['border-radius:50%;background:none', 'Ring', 'smaller means home Wi-Fi only, broken means offline']
      ],
      welcome: 'Your phone sits in the middle. While the moon goes round, your files can be opened from anywhere.',
      moves: {
        off: 'The planet is pale, the ring is faint, and the moon rests at the bottom.',
        starting: 'The moon whizzes round quickly as everything wakes up.',
        on: 'The moon circles slowly, one lap every 18 seconds.',
        busy: 'The moon speeds up and carries file cards round with it.',
        waiting: 'The ring’s dashes move and the moon blinks where it is.',
        local: 'The orbit shrinks closer in: you can only reach it nearby.',
        nofolder: 'The planet is just a dashed outline, and a red flag hops beside it.',
        offline: 'The ring breaks and the moon stops, grey.',
        needs: 'The planet and moon are pale, and a red flag hops beside them.'
      },
      good: ['Tells the “your phone is at the centre” story well', 'Very calm motion', 'The moon going round is a clear “it’s working” signal'],
      watch: ['The most “techy” of the five', 'Less warm than the House or the Sunrise', 'Folder problems need the red flag'],
      pieces: ['1 ring, 1 planet circle, 1 moon circle', 'A small phone drawn on the planet', '2 file cards that ride with the moon', 'Red flag with a “!”'],
      motion: ['Moon: one lap every 18 s (5 s when moving files, 1.6 s when starting)', 'Reconnecting: ring dashes move, 1.4 s loop', 'Moon blinks: 1.6 s loop', 'Flag hops: 2.2 s loop'],
      still: 'The moon parked at the top of its ring. Every state still reads from the ring, the colours and the file cards; the moon just stops going round.',
      glyphNote: 'The ring and moon read at 24 dp. The little phone on the planet disappears in a one-colour icon.'
    },
    clay: {
      file: 'element-clay.html',
      tag: 'One soft, matte pebble of clay sits at the centre. It rests flat when your cloud is off, lifts and breathes when it’s on, and drips little droplets when files move.',
      parts: [
        ['background:var(--yellow);border-radius:48% 52% 45% 55%', 'The pebble', 'your cloud. Its height, shape and colour are the status.'],
        ['background:var(--yellow);border-radius:50%;width:14px;height:14px', 'Droplets', 'your files. They break off when sending and merge back in when receiving.'],
        ['background:var(--paper-4);border:0;border-radius:50%;height:9px', 'Floor shadow', 'how high it floats. Flat on the floor means off.']
      ],
      welcome: 'This little pebble is your cloud. Give it a folder and it wakes up.',
      moves: {
        off: 'Flat, still and heavy on the floor, in muted grey clay.',
        starting: 'It gathers itself up from flat, stretches tall, settles round and turns yellow.',
        on: 'Lifted off the floor and breathing slowly. Its outline drifts between three pebble shapes.',
        busy: 'It ripples faster. Droplets break off to the right (sending) and merge in from the left (receiving).',
        waiting: 'It goes pale and holds its breath, with a slow dashed outline moving round it.',
        local: 'It breathes inside a small blue bubble: you can only reach it from your home Wi-Fi.',
        nofolder: 'A piece is missing from its side, shown as a dashed outline, and a red drop hops above it.',
        offline: 'It sinks, goes grey and gets a crack. No breathing.',
        needs: 'It slumps a little and breathes slowly, and a red drop hops above it.'
      },
      good: ['The most alive and friendly of the five', 'Looks handcrafted, not corporate; nothing else in the app looks like it', 'Off vs on is obvious from height alone: flat on the floor or floating', 'A pebble is a simple, ownable logo shape'],
      watch: ['Abstract: it can’t point at which part broke, so problems lean on the words and the red drop', 'Steps away from the Bauhaus circle, square and triangle in the wordmark', 'Morphing outlines take more care to build than the others', 'The breathing must stay slow, or it starts to feel anxious'],
      pieces: ['One smooth 12-point pebble outline, plus a hard-shadow copy', 'A lighter highlight shape and a few grain specks for the matte clay feel', 'A floor shadow ellipse', 'Small droplet circles; a red drop with a “!”'],
      motion: ['Breathing: lifts 4 px and grows 4%, 5 s loop (8 s when waiting)', 'Shape drift: between three pebble outlines, 9 s loop (2.4 s when moving files)', 'Droplets: break off or merge in, 1.8 s', 'Starting: rises from flat to round, 3.2 s'],
      still: 'The pebble resting in its first shape. Off (flat and grey), on (floating and yellow) and the problems still read from height, colour and the red drop. “Moving files” looks like “on” without the droplets moving.',
      buildNote: 'Every piece is a plain shape with no blur or glow. The outline morphs between pebble shapes that share the same 12 points, so Compose can redraw it each frame by blending those points. It’s more work than the other four, but still plain Canvas drawing.',
      glyphNote: 'As a one-colour icon it becomes a plain pebble: clear and friendly at 24 dp, but it can’t show any state there.'
    }
  };
  const NEW = ['fire', 'weather', 'puff', 'balloon', 'cloudphone'];
  const OLD = ['trio', 'house', 'sun', 'orbit', 'clay'];
  const STORY = [['off', 2600], ['starting', 2800], ['on', 4200], ['busy', 3600], ['on', 2400], ['waiting', 3600], ['on', 2400], ['local', 3200], ['offline', 3200], ['on', 2400], ['nofolder', 3600], ['needs', 3200]];

  function build() {
    const K = document.body.dataset.kind;
    const isNew = NEW.includes(K), ORDER = isNew ? NEW : OLD;
    const E = window.EnablitElement, M = window.Mock, P = PAGES[K], ms = M.ms;
    const name = E.KINDS[K].name;
    const stateOf = id => E.STATES.find(s => s.id === id);
    const el = (state, style = '', cls = '') => `<div class="el${cls ? ' ' + cls : ''}" data-kind="${K}" data-state="${state}"${style ? ` style="${style}"` : ''}></div>`;
    const silhouette = `<span class="g white noanim">${E.svg(K, 'on')}</span>`;
    const glyph = P.glyph ? `<span class="g">${P.glyph}</span>` : silhouette;

    const header = `<header class="topbar">
      <a class="wordmark" href="index.html"><span class="dots"><i></i><i></i><i></i></span>enablit</a>
      <nav class="pagenav" aria-label="Mockup pages"><a href="index.html">Principles &amp; element</a><a class="on" href="${PAGES.fire.file}">The elements</a><a href="flow.html">Setup &amp; tour</a><a href="errors.html">Errors</a><a href="colors.html">Colour kits</a></nav>
      <div class="picker" style="margin-left:auto">
        <nav class="seg" aria-label="Element pages">${ORDER.map(k => `<a href="${PAGES[k].file}" class="${k === K ? 'on' : ''}"${k === K ? ' aria-current="page"' : ''}><span class="el noanim" data-kind="${k}" data-state="on"></span>${E.KINDS[k].short}</a>`).join('')}<a href="${isNew ? PAGES.trio.file : PAGES.fire.file}" style="color:var(--ink-2)">${isNew ? 'Earlier ideas' : 'New ideas'}</a></nav>
        <div class="seg" role="group" aria-label="Motion"><button type="button" data-motion="on" class="on">Motion</button><button type="button" data-motion="off">Still</button></div>
      </div>
    </header>`;

    const hero = `<section class="section"><div class="ehero">
      <div>
        <div class="eyebrow"><span class="num">${ORDER.indexOf(K) + 1} of ${ORDER.length}</span>${isNew ? 'New idea' : 'Earlier idea'}</div>
        <h1>${name}</h1>
        <p class="tag">${P.tag}</p>
        <div class="parts">${P.parts.map(([s, n, d]) => `<div><i style="${s}"></i><span><b>${n}</b> · ${d}</span></div>`).join('')}</div>
      </div>
      <div class="stage" id="stage">
        ${el('on', '', '')}
        <div class="state" id="st-title"></div><div class="hint" id="st-hint"></div>
        <div class="moves" id="st-moves"></div>
        <div class="chips" role="group" aria-label="Show a state">${E.STATES.map(s => `<button type="button" data-s="${s.id}">${s.name}</button>`).join('')}</div>
        <div class="playbar"><div class="seg"><button type="button" id="play" class="on">${ms('play_arrow')}Play a day</button></div><span id="play-note">Playing a day in the life. Tap any state to stop.</span></div>
      </div>
    </div></section>`;

    const states = `<section class="section">
      <div class="eyebrow"><span class="num">1</span>Every state</div>
      <h2>All nine states, and what you’d see</h2>
      <p class="lede">These are the nine things your cloud can really be doing, taken from the app’s own states and error list. Each card shows the drawing, the words on Home, and what moves.</p>
      <div class="states9">${E.STATES.map(s => `<div class="scard">${el(s.id)}<div><h3>${s.name}</h3><div class="says"><b>${M.HOME[s.id].title}</b>${M.HOME[s.id].hint}</div><p>${P.moves[s.id]}</p></div></div>`).join('')}</div>
    </section>`;

    const welcome = `<div class="phone">${M.statusBar()}<div class="body center welcome">
        <div class="steps"><i class="on"></i><i></i><i></i><i></i><i></i><i></i></div>
        ${el('starting')}
        <div class="title-xl" style="margin-top:10px">Hi! Let’s make your own cloud.</div>
        <p class="t-sub" style="margin:10px 0 0">${P.welcome}</p>
        <div class="stack" style="width:100%;margin-top:auto"><a class="btn main block">Let’s go${ms('arrow_forward')}</a><a class="btn ghost block">How does it work?</a></div>
      </div></div>`;
    const quiet = `<div class="inline-note">${el('waiting')}<div><b>Enablit online is waking up</b>It naps when nobody’s using it. Your files are safe.<div class="t-small" style="display:flex;gap:6px;align-items:center;margin-top:6px">${ms('autorenew')}Trying again by itself</div></div></div>`;
    const stopShot = `<div class="phone">${M.statusBar()}<div class="body center">
        ${el('nofolder', 'width:200px;height:200px;margin-top:30px')}
        <div class="title-l" style="margin-top:8px">Can’t find your folder</div><p class="t-sub" style="margin:8px 0 0">Your USB drive may be unplugged, or the folder was moved. Your files are safe on the drive.</p>
        <div class="stack" style="width:100%;margin-top:auto"><a class="btn main block">Choose folder again</a><a class="btn ghost block">I plugged it back in</a></div>
        <div class="details" style="width:100%">${ms('expand_more')}Details for support</div></div></div>`;
    const phones = [
      [welcome, 'Setup · Welcome', 'The first thing you see. The element is already putting itself together.'],
      [M.home('on'), 'Home · On', 'The element is the on/off button. Your link sits right under it.'],
      [M.home('busy'), 'Home · Moving files', 'It gets a little busier. The words say what’s moving.'],
      [M.home('waiting', { card: quiet }), 'Home · Reconnecting', 'A quiet problem that fixes itself, so there’s no button.'],
      [stopShot, 'Stop · Folder missing', 'The element shows what’s wrong. One button fixes it.']
    ];
    const side = (state, line) => `<div class="side"><div class="it on">${ms('folder', true)}Files</div><div class="it">${ms('swap_vert')}Activity</div><div class="it">${ms('link')}Sharing</div><div class="it">${ms('more_horiz')}More</div>
        <div class="phonecard">${el(state)}<div><b style="font-size:13px">Pratham’s phone</b><div class="t-small">${line}</div></div></div></div>`;
    const bar = `<div class="bar"><i></i><i></i><i></i><span class="url"><span class="ms" style="font-size:14px">lock</span>enablit.link/7KQ-29F</span></div>`;
    const deskFiles = `<div class="desk">${bar}<div class="screen">${side('busy', 'Moving 3 files')}<div class="main-area">
        <div class="card yellow banner">${el('on')}<div><b style="font:700 19px var(--head)">Welcome to your cloud</b><p class="t-sub" style="margin:4px 0 0">These are the files on your phone. Drop anything here to send it over.</p></div></div>
        <div class="list" style="margin-top:16px">
          <div class="li"><span class="ico y">${ms('folder', true)}</span><div class="txt"><b>Photos</b><span>214 items</span></div></div>
          <div class="li"><span class="ico">${ms('description')}</span><div class="txt"><b>Report.pdf</b><span>1.2 MB · Sending…</span></div></div>
          <div class="li"><span class="ico">${ms('movie')}</span><div class="txt"><b>Trip.mp4</b><span>480 MB · Yesterday</span></div></div>
        </div></div></div></div>`;
    const deskDown = `<div class="desk">${bar}<div class="screen">${side('offline', 'Can’t reach it')}<div class="main-area" style="display:flex;flex-direction:column;align-items:center;text-align:center">
        ${el('offline', 'width:170px;height:170px;margin-top:10px')}
        <div class="title-l" style="margin-top:6px">Can’t reach your phone</div>
        <p class="t-sub" style="margin:6px 0 14px;max-width:420px">Your phone may be off the internet, or Enablit was paused. Check these on the phone:</p>
        <div class="list" style="text-align:left;width:100%;max-width:420px">
          <div class="li"><span class="ico">1</span><div class="txt"><b>Is it on Wi-Fi or mobile data?</b></div></div>
          <div class="li"><span class="ico">2</span><div class="txt"><b>Is Enablit open and on?</b></div></div>
          <div class="li"><span class="ico">3</span><div class="txt"><b>Is battery set to Unrestricted?</b></div></div>
        </div>
        <div class="t-small" style="display:flex;gap:6px;align-items:center;margin-top:12px">${ms('autorenew')}Trying again every few seconds</div></div></div></div>`;
    const context = `<section class="section">
      <div class="eyebrow"><span class="num">2</span>In the app</div>
      <h2>${name} on real screens</h2>
      <p class="lede">The same screens drawn for every candidate, so you can flip between the pages and compare like for like.</p>
      <div class="flow">${phones.map(([h, t, d], i) => `<div class="shot">${h}<div class="cap"><h4><span class="n">${String.fromCharCode(65 + i)}</span>${t}</h4><p>${d}</p></div></div>`).join('')}</div>
      <div class="grid cols-2" style="margin-top:28px">
        <div>${deskFiles}<div class="cap"><h4><span class="n">F</span>Web · Files</h4><p>On the laptop, the element sits in the corner and shows the phone’s state.</p></div></div>
        <div>${deskDown}<div class="cap"><h4><span class="n">G</span>Web · Can’t reach your phone</h4><p>The same drawing explains the problem on the laptop as on the phone.</p></div></div>
      </div>
    </section>`;

    const sizes = `<section class="section">
      <div class="eyebrow"><span class="num">3</span>Small sizes and the icon</div>
      <h2>How small can it go?</h2>
      <p class="lede">The element has to work as a big hero, a small badge in the web console, a status-bar icon and maybe the app icon.</p>
      <div class="grid cols-2">
        <div class="panel"><h3 style="font-size:18px;margin-bottom:14px">In colour</h3>
          <div class="sizes">${[[120, 'Home'], [80, 'Setup'], [56, 'Cards'], [44, 'Web'], [28, 'Inline'], [20, 'Tiny']].map(([z, l]) => `<figure>${el('on', `width:${z}px;height:${z}px`, 'noanim')}<figcaption>${z} px<br>${l}</figcaption></figure>`).join('')}</div>
        </div>
        <div class="panel"><h3 style="font-size:18px;margin-bottom:6px">Status bar and notification</h3>
          <p class="t-sub" style="margin:0 0 12px">${P.glyphNote}</p>
          <div class="sbar"><span>9:41</span>${glyph}${P.glyph ? `<span class="t-small" style="color:#bbb">proposed</span>${silhouette}<span class="t-small" style="color:#bbb">as drawn</span>` : ''}<span class="spacer"></span>${ms('wifi')}${ms('battery_5_bar')}</div>
          <div class="closeup">${P.glyph ? `<figure><div class="ink"><span class="g">${P.glyph}</span></div><figcaption>Proposed icon</figcaption></figure>` : ''}<figure><div class="ink"><span class="g white noanim">${E.svg(K, 'on')}</span></div><figcaption>${P.glyph ? 'As drawn' : 'One colour'}</figcaption></figure><span class="t-small">Close up. Android keeps only the outline, so colours and inner details disappear.</span></div>
          <div class="notif">${el('on', '', 'big')}<div style="flex:1"><div class="app">${P.glyph ? `<span class="g" style="filter:brightness(0)">${P.glyph}</span>` : `<span class="g black noanim">${E.svg(K, 'on')}</span>`}Enablit · now</div><b>Your cloud is on</b><div class="t-small">Open your files at enablit.link/7KQ-29F</div></div>${ms('expand_more')}</div>
        </div>
      </div>
      <div class="panel" style="margin-top:16px"><h3 style="font-size:18px;margin-bottom:4px">If it became the app icon</h3>
        <p class="t-sub" style="margin:0 0 16px">The app icon is still undecided: we can keep today’s icon or make one from the element. These are quick drafts, not finished icons.</p>
        <div class="icons">${[['var(--paper)', 'Paper'], ['var(--yellow)', 'Yellow'], ['var(--blue)', 'Blue']].map(([bg, l]) => `<figure><div class="tile" style="background:${bg}">${el('on', '', 'noanim')}</div><figcaption>${l}</figcaption></figure>`).join('')}
          ${[['var(--paper)'], ['var(--yellow)'], ['var(--blue)']].map(([bg]) => `<figure><div class="tile sm" style="background:${bg}">${el('on', '', 'noanim')}</div><figcaption>Home screen size</figcaption></figure>`).join('')}</div>
      </div>
    </section>`;

    const build = `<section class="section">
      <div class="eyebrow"><span class="num">4</span>Trade-offs and build</div>
      <h2>What’s good, what to watch, how it’s made</h2>
      <div class="build">
        <div class="panel"><h4>${ms('thumb_up')}Good</h4><ul>${P.good.map(x => `<li>${x}</li>`).join('')}</ul><h4 style="margin-top:16px">${ms('visibility')}Watch out</h4><ul>${P.watch.map(x => `<li>${x}</li>`).join('')}</ul></div>
        <div class="panel"><h4>${ms('category')}Pieces</h4><ul>${P.pieces.map(x => `<li>${x}</li>`).join('')}</ul><h4 style="margin-top:16px">${ms('animation')}Motion</h4><ul>${P.motion.map(x => `<li>${x}</li>`).join('')}</ul></div>
        <div class="panel"><h4>${ms('pause_circle')}Still version</h4><p class="t-sub" style="margin:0 0 12px">${P.still}</p><div class="row" style="gap:10px">${['on', 'busy', 'waiting'].map(s => `<figure style="margin:0;text-align:center">${el(s, 'width:84px;height:84px', 'noanim')}<figcaption class="t-small">${stateOf(s).name}</figcaption></figure>`).join('')}</div>
          <p class="t-small" style="margin:12px 0 0">${P.buildNote || 'Every piece is a plain shape with position, rotation, opacity or dashes. No blur or glow filters, so it draws directly with Compose Canvas, like today’s fire.'}</p></div>
      </div>
    </section>`;

    const pager = `<section class="section">
      <div class="eyebrow">Compare</div>
      <h2>See the others</h2>
      <div class="pager">${ORDER.map(k => `<a href="${PAGES[k].file}" class="${k === K ? 'on' : ''}"><span class="el" data-kind="${k}" data-state="on"></span><div>${E.KINDS[k].name}<span>${k === K ? 'You’re here' : 'Open this page'}</span></div></a>`).join('')}</div>
      <p class="note" style="margin-top:14px">Each page draws the same screens and sizes, so you can switch between them and compare like for like. The Principles page has the first four side by side.</p>
    </section>`;

    document.body.innerHTML = header + `<main class="wrap">${hero}${states}${context}${sizes}${build}${pager}</main>`;
    document.title = `Enablit · ${name}`;
    // Shared phone templates (Mock.home) don't name an element, so pin them to this page's element.
    document.querySelectorAll('main .el:not([data-kind])').forEach(n => { n.dataset.kind = K; });
    E.renderAll();

    // Motion / Still
    document.querySelectorAll('[data-motion]').forEach(b => b.addEventListener('click', () => {
      document.body.classList.toggle('still', b.dataset.motion === 'off');
      document.querySelectorAll('[data-motion]').forEach(x => x.classList.toggle('on', x === b));
      E.syncMotion();
    }));

    // State player
    const stage = document.querySelector('#stage .el');
    const chips = [...document.querySelectorAll('.chips button')];
    const playBtn = document.getElementById('play');
    const note = document.getElementById('play-note');
    let timer = null, i = 0;
    function show(s) {
      stage.dataset.state = s;
      stage.innerHTML = E.svg(K, s);
      document.getElementById('st-title').textContent = M.HOME[s].title;
      document.getElementById('st-hint').textContent = M.HOME[s].hint;
      document.getElementById('st-moves').textContent = P.moves[s];
      chips.forEach(c => c.classList.toggle('on', c.dataset.s === s));
      E.syncMotion(stage.parentNode);
    }
    function step() { const [s, d] = STORY[i % STORY.length]; show(s); i++; timer = setTimeout(step, d); }
    function stop() { clearTimeout(timer); timer = null; playBtn.classList.remove('on'); note.textContent = 'Paused. Press play to watch a day in the life.'; }
    function play() { stop(); playBtn.classList.add('on'); note.textContent = 'Playing a day in the life. Tap any state to stop.'; step(); }
    chips.forEach(c => c.addEventListener('click', () => { stop(); show(c.dataset.s); }));
    playBtn.addEventListener('click', () => (timer ? stop() : play()));
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) { show('on'); stop(); } else play();
  }

  document.addEventListener('DOMContentLoaded', build);
})();
