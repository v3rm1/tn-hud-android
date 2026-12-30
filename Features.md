# TN-HUD: every feature and how to get to it

This is the complete list, grouped by where you meet a feature. Each entry says what it does and the way in: a gesture, something to type or say, or a place in the settings.

How to read the ways in:

- **Search** means the search bar: tap *apps* under the home, then *search*. The same words work in Ask.
- **Ask** means type or say it to Ask (tap *ask* under the home, or hold both volume keys).
- **Settings › Group › Card** is a place in TN-HUD's own settings (search `settings`).
- *Off by default* is stated where it applies. Everything else is on once its permission is there. [All switches](#all-switches) lists each one with its default.

Contents: [Gestures at a glance](#gestures-at-a-glance) · [Setting up](#setting-up) · [Home](#home) · [Apps and the search bar](#apps-and-the-search-bar) · [Panel and status bar](#panel-and-status-bar) · [Thread over apps, the switcher](#thread-over-apps-the-switcher) · [Pop-ups and notifications](#pop-ups-and-notifications) · [Lock screen](#lock-screen) · [Screen saver](#screen-saver) · [Calls and people](#calls-and-people) · [Volume, keys and movements](#volume-keys-and-movements) · [Ask](#ask) · [Keyboard](#keyboard) · [Days, plans and errands](#days-plans-and-errands) · [Focus, quiet and modes](#focus-quiet-and-modes) · [Places, paths and weather](#places-paths-and-weather) · [Photos](#photos) · [Kitchen](#kitchen) · [Music and games](#music-and-games) · [Devices](#devices) · [Privacy and security](#privacy-and-security) · [Shizuku, Termux and scripts](#shizuku-termux-and-scripts) · [Obsidian and the PC](#obsidian-and-the-pc) · [Look, sound and motion](#look-sound-and-motion) · [Backup, updates and faults](#backup-updates-and-faults) · [Pages and actions](#pages-and-actions) · [Typed commands](#typed-commands) · [All switches](#all-switches)

## Gestures at a glance

### Home

| Where | Gesture | What happens |
|---|---|---|
| Ring | Drag along it | Scrubs the day; past midnight it is the next day or the one before |
| Ring | Tap an event | Opens it |
| Ring | Tap with two fingers | The time is struck, as by a minute repeater |
| Ring | Hold an event, drag | Moves it; held near an end, changes its length |
| Ring | Hold free time | Plans the gap |
| Ring | Two fingers spread | The next six hours |
| Ring | Drag the mark at now | "What if I leave then": what you would make or miss |
| Ring | Pull an event inward | What has to happen before it, and by when |
| Middle of the ring | Tap | Opens what it says |
| Middle of the ring | Hold | Ask listens |
| Middle of the ring | Swipe sideways | Steps through the next three events |
| Middle of the ring | Swipe down | Puts away what it shows |
| Middle of the ring | Swipe up | "What now": what fits into the time you have free |
| Thread | Slide along it | The ring goes to that time |
| Thread | Pull aside | Starts something new at that time |
| Thread | Tap | Shows the time there |
| Thread | Hold | Plans the free time, or opens the event |
| Thread | Two fingers apart | That part of the day in five-minute steps; tap to close |
| A row | Tap | Opens it, or shows what can be done; a task is ticked |
| A row | Swipe left | Clears it |
| A row | Swipe right | The likeliest action: join, go, an hour later. A deeper pull puts a task off to tomorrow. Start away from the screen's edge |
| A row | Hold | Its menu: pin, hide, snooze, why it is there |
| A row | Hold, then pull sideways | Drags its text out, to drop into another app |
| View names | Tap another name | Changes the view: NOW, WORLD, FOCUS, OPS |
| View names | Tap the bright name | All figures of that view, or the day again |
| Empty space | Hold, or two fingers apart | Shows the map until you let go |
| Page | Short pull down | Refreshes |
| Page | Long pull down, left side | Notifications |
| Page | Long pull down, right side | Quick settings |
| Page | Drag right | The panel, with the phone's readouts |
| Shortcuts | Tap | Dialler, ask, apps, mail, messages |
| Shortcuts | Hold | What can be done with that one, or choose another app |
| Shortcuts | Swipe up | The apps, by letter |

The four gestures *swipe up from the shortcuts*, *swipe down left*, *swipe down right* and *home button while home* can each do something else: **Settings › Home › Gestures**. They can run any page or action, open an app, the search bar, the switcher, the torch, the camera and more.

### Everywhere else

| Where | Gesture | What happens |
|---|---|---|
| Status bar, over any app | Tap (left half) | Opens the panel |
| Status bar, over any app | Swipe sideways | Opens the switcher |
| Right edge, over any app | Tap or pull the thin line | The thread: what fits this screen, and the open apps |
| Bottom edge | Swipe up and hold | The switcher (off by default, needs Shizuku) |
| Pop-up | Tap | Opens it |
| Pop-up | Swipe up | Puts it away; it stays in the panel |
| Pop-up | Swipe sideways | Clears the notification |
| Pop-up | Pull down, or *more* | Opens it out: all of the text and every action |
| Pop-up | Hold | That app's notification settings |
| Panel | Swipe a row right | Opens it |
| Panel | Swipe a row left | Dismisses it |
| Panel | Swipe up from the end of the list | Closes the panel |
| Incoming call | Pull the light up | Answers |
| Incoming call | Pull the light down | Declines |
| Both volume keys | Hold for about a second | Ask listens |
| Volume down | Twice, screen off | Buzzes the time (off by default, needs Shizuku) |
| Phone | Lay face down, still for 3 s | Goes quiet; picked up, it is back |
| Phone | Shake three times | Confirms what Ask proposes |
| Phone | Lift | Puts the newest notification on the lock screen again |
| S Pen | Pull it out | A short sheet of actions |

A drawing of the ring's gestures is on the phone too: type `help` to Ask.

## Setting up

Nothing here is compulsory: a feature without its permission stays quiet or says what it needs. `doctor` in Ask lists what works; `self test` checks each feature that depends on Shizuku or the phone's build.

1. **Home app.** Settings › Apps & panel › Home app.
2. **Lock screen and wallpaper.** Settings › Look › Wallpaper; choose *Home and lock screens* in the preview.
3. **Notifications.** Install TN-HUD Link and allow it notification access: Settings › Security & permissions › Notification link. Without it there are no messages, no music and no pop-ups.
4. **Panel, pop-ups, thread over apps.** Allow TN-HUD's accessibility service: Settings › Apps & panel › Panel everywhere.
5. **Location, calendar, contacts, files.** Settings › Security & permissions. *Every file* lets the search bar find documents and downloads.
6. **Shizuku**, for what an app may not do by itself (marked *needs Shizuku* below): install it, start it, allow TN-HUD.
7. **Termux**, for commands, scripts and the Obsidian vault.
8. **Ask.** Settings › Ask & learning › On-device model › Download & set up (2.59 GB, once).
9. **Keyboard, phone app, assistant, screen saver.** Each is chosen in Android's own settings; TN-HUD's settings have a button for each.

## Home

The home is one day: a ring with the whole day, the thread with what is still to come, and up to three figures that need you.

- **The ring.** Noon on top, midnight at the foot, coloured by the hour. Events are thicker stretches, a mark stands at now. *Way in:* always there; gestures above.
- **The thread.** The day's events, tasks, messages, bills, sunrise and rain at the time they happen, times on the left. Time is wide around now and tight far from it. *Way in:* always there.
- **Four views.** NOW (the day), WORLD (weather, sky, the way around), FOCUS (what there is to do), OPS (the phone, security, who waits). They follow the situation; one you pick holds for 30 minutes. *Way in:* tap a name at the top, or search `world view`.
- **The launcher follows you.** The home and the lock choose their view from what you do, where you are and what is planned: *focus* while you focus or an event is on, *ops* when the phone needs a look, *world* before an event with a place and when you are out, and the view you usually pick yourself at this place and time (after four picks). Rows you open here come up; the two right words under the home become the apps you use here unless you chose them (hold one › *what you use here and now* gives it back). A view you pick holds for half an hour; nothing moves under the finger. *Say:* `why this view`, `forget what the launcher learnt`. *Switch:* Settings › Home › Home › Views follow the situation.
- **It guesses what comes next.** Five ways of guessing the next app (by place and hour, by the phase of your day, by the last four apps, by days from the same stretch of life, by how soon you leave) are tested on your own last nine days, and the mix chooses the likely apps only once it clearly beats plain counting. It notices when life changed, such as a trip, and then leans on the days like now. *Say:* `how good are your guesses`.
- **Ask the forecast.** *Say:* `chance I'm home by 18:00`, `how likely am I to be at work at 9`, `when do I have to leave work to be home by 19:00, 90 % sure`, `when do I have to leave work to be in bed by 23:00`. Counted from the plays of the day, your own trips and your own evenings; 80 % where you name none.
- **The rest of the day, played ahead.** 400 plays of the day drawn from your own stays, with events that have a place: when you leave, where you will be, when you are home. If you usually leave within half an hour, the home turns to *world*. *Say:* `how does my day go`, `where will I be at 18:00`.
- **Calmer rows.** A row moves only when that is worth it, one that repeats what a row above says gives way, one you open before leaving comes up shortly before, and now and then one stands third for two hours as a trial. Hold a row for why it is there.
- **The guessed day.** Below what is planned the thread goes on with what your days suggest: when you leave, where you will be, with how likely that is; a guess is always dimmer than something planned. The ring glows just outside where you usually leave: short and bright for a habit, long and faint when it is open. *Way in:* by itself after about a week. Hold a guess to make it an event, tap it for an alarm, swipe it left if it is wrong. *Switch:* Settings › Home › Home › The guessed day.
- **Two evenings.** When your evenings go two ways, both stand there at 20:00. Tap one to count on it: the time you leave, the free time and, for home or work, the departures follow. *undecided again* takes it back.
- **What is different today.** A few words at the right above the rows: "usually gone by now", "quietest Tuesday in 4 weeks".
- **The day fits the moment.** On foot the next three things, larger; winding down at home what is left and tomorrow's first event; unlocked for a glance, one answer (who wrote, the way out, what comes next). It changes only while the screen is off or as you unlock; a tap on the line above brings the whole day back. The glance starts only once your unlocks could be told apart reliably. *Switch:* Settings › Home › Home › The day fits the moment.
- **The next step.** Back home from an app, the likely next one stands above the keys at the foot, on the side you last touched; unsure, there is nothing. It goes after ten seconds.
- **Not like this.** Hold one of the rows that need you and push it down: it stays down at this place and in this phase of the day, for a while. Also in the menu of every figure. Alerts can't be pushed away.
- **The week as a weave.** A thread for each day through the hours; they lie together where two days were at the same place. *Way in:* search `weave`.
- **Growth rings.** The last year as a trunk: a ring for each day, wide when much was going on. *Way in:* search `rings`.
- **The river of places.** How your time at each place widened and narrowed over up to thirteen weeks. *Way in:* search `river`.
- **The delta of your walks.** A year of paths as one river system: the more often you went a way, the wider it is. *Way in:* search `delta`.
- **The orbit of your sleep.** Each night a point by bedtime and wake-up, joined to a curve; tight when steady. *Way in:* search `orbit`.
- **Focus figures.** Each focus session leaves the figure two pendulums draw: finer for a long one, broken where you unlocked the phone. *Way in:* search `figures`.
- **When it changed.** The day from which on a habit lay elsewhere (sleep, steps, screen, bedtime and more), and what else shifted that week; only steps that chance would hardly give. *Way in:* search `changes`. Needs eighteen days.
- **The day developed.** Photos, people and places of a day on one sheet that comes up like a print, the busy hours first. *keep it* saves it to Pictures/TN-HUD and, with Termux, into the vault's `phone/Days.md`. *Way in:* search `develop`.
- **Service intervals.** What you do every so often, each with the time you usually leave between: tasks of the same words ticked three times, people you are in touch with by a rhythm, and what you tell Ask: `just descaled the machine`. The line runs empty at your own pace. *Way in:* search `service`.
- **The month as a score.** Sleep, steps, focus, meetings, screen, music and daylight day by day, a line each; a bracket joins two that move together, with how surely. *Way in:* search `score`.
- **The true sun.** How far the sun is from the clock today, when it stands highest here, and the figure of eight it draws over a year. *Way in:* search `sundial` or `true sun`.
- **Contact sheet.** The photos of a day in frames with their numbers. Tap a picture to open it, its number to mark it with a red pencil. A day of fifteen photos or more has a light leak at the edge. *Way in:* search `contact`.
- **Phases of the day.** What your days are made of, along a line, joined by strokes as thick as you usually pass that way; tap one for how long it lasts and what follows. *Way in:* search `phases`.
- **The last hour, large.** When something begins or you have to leave within the hour, the ring turns from the whole day into that hour: the moment on top, the minutes left at each quarter, the mark at now running towards it. *Way in:* by itself; touch the ring for the whole day, the hour comes back after a minute. *Switch:* Settings › Home › Home › The last hour, large.
- **Rows that ripen.** An event more than three hours away is a line like the others; then its place shows, an hour and a half ahead the way there and what can be done, and in the last twenty minutes it is the largest thing on the thread. *Way in:* by itself; a tap opens any row in full.
- **What follows an event.** For twenty minutes its row turns into what usually comes next: the app you mostly open after events of that name (three times or more), the way home, a note, the next task. The one you usually choose leads. *Way in:* tap the row; swipe it left to be rid of it. *Switch:* Settings › Home › Home › What follows an event.
- **Room goes to what matters.** On *now* every row bids for the room by how near it is, how long someone waits, when it is due and how often you do something with such rows. It gets its name, a line, or a line with what it says; the rest is named at the foot ("3 more wait"), a tap brings it. Events, what is due and what runs never wait. It changes as the home comes up or a row comes in, not while you look. *Switch:* Settings › Home › Home › Room goes to what matters.
- **Nothing cut off.** A title that doesn't fit is said in fewer words, not cut with three dots: "design review with Jon in room 2", "design review with Jon", "design review". What turns the meaning ("cancelled", "not") is never left out, and what people wrote is left as it is. *Way in:* by itself.
- **Seen rows shrink.** After a few looks at a row without doing anything about it, it is only its name until something about it changes. Three looks at first, then as many as you usually take before you act on that sort of row. What is due, alerts and events never shrink. *Switch:* Settings › Home › Home › Seen rows shrink.
- **Your order.** The words under an open row stand in the order you choose them in, and a swipe to the right on a row does what you usually do with such a row; its name shows before you let go. Pull further for the usual swipe. *Way in:* by itself after three or four times; "forget what the launcher learnt" clears it.
- **Drag it up, once.** Put a figure above another and the launcher works out what about it matters to you here (people, money, what is due, getting around, the phone, the body), says so, and orders the others by it too; the day's rows get their room by the same measure. Each place has its own. *Way in:* hold a figure on the home and draw it up; among all figures, drag one between two others.
- **Taken back.** A suggestion you undo, or leave again within ten seconds, counts against itself at this place and time: "less often here". *Way in:* by itself, for the next app, a search that starts ahead, and your own swipes.
- **Gestures sized to you.** A hold begins a little after your own longest taps (0.3 to 0.65 s), a swipe needs as much as your own swipes do (36 to 72 dp). *Way in:* by itself after 40 taps and 20 swipes. *Switch:* Settings › Home › Home › Gestures sized to you.
- **How sure a guess must be.** Draw a guess to the right, or hold it and slide either way: less likely ones go or come as the finger moves. The likeliest always stays, to slide back by. It also holds for the next app above the keys.
- **A figure under the rows.** Where there is room under the last row, one figure when it has something to say: what it is, its words, and under it how to read it. Tap it for what it is about, swipe it left to be rid of it here for a while. *Switch:* Settings › Home › Home › A figure under the rows. The first of these that applies:
  - *departures*, each as tall as your chance to catch it from here: "the 17:42 is safe, the 17:32 one in three"; when you are about to leave or stand near a stop
  - *rain*, until when it is dry or when it stops
  - *charge*, until your bedtime as it went on your own evenings: "about 12 % left at 23:15"; only when it may run short
  - *sleep*, your last seven nights and tonight's up to the alarm: "7 h 10 if you go to bed now"; from an hour and a quarter before your bedtime, at home
  - *pace*, apps opened today against the middle half of your days like this one, only when today lies outside it
  - *evening*, the ways the rest of the day may go, as a fan of lines from now: apart where it is open, together where it is settled
  - *slipped*, the open tasks you put off most, from four times on, a mark for each move
  - *knots*, plans of one day that wait for each other, as strands that cross: "standup half an hour over moves 2 others"
  - *people*, how close you are to the few you are most in touch with, against your own rhythm: "Anna: 18 days quiet, usually every 5"
  - *land*, today against your usual day of this name: "fuller than a usual Wednesday from 16 to 20"; until 15:00
  - *today*, from 20:00, what the day went to: people, work, screen, outside
  - *week*, the coming seven days as hills, the freest evening bright
- **Free time that is free.** A fine line inside the ring marks the free time ahead you can really use: less the ways to the next events and what the ones before usually run over. *Switch:* Settings › Home › Home.
- **Ends that fray.** The end of an event that has run over by different amounts frays on the ring, each line as long as it ran on in a fifth of all cases; a sharp end can be trusted. *Way in:* by itself after three times.
- **Where today went.** From 19:00 the strokes of the ring's finished part have the colour of what each quarter of an hour went to: people violet, work blue, screen orange, outside green.
- **One question a day.** In the morning about today, from six in the evening about tomorrow: "Work or home tomorrow?". Asked only when the answer settles much of what is open; the guesses then go by it. *Way in:* by itself; tap the row for the two answers, swipe it left for "not today". Three passed over in a row: a week of silence. *Switch:* Settings › Home › Home › One question a day.
- **Yesterday, guessed and real.** A past day shows the morning's guesses beside the time it really was; what went differently is orange. *Way in:* swipe the line above the rows to the right. The first row says whether the day counts for the guesses: swipe it left to leave the day out, or tap it for *ill*, *a holiday*, *not a usual day*.
- **Different lives.** Working from home for a week, days off and trips are told from the ordinary life within two or three days, or at once by an all-day event such as "Urlaub". The guesses then go by the days like it, and a week away doesn't spoil the ordinary ones. *Say:* `which week is this`.
- **A task where you usually do it.** Open tasks stand in the free time at the hour you ticked similar ones off, and where you are likely to be; the day slips, they move. *Way in:* by itself after five tasks ticked off.
- **What it has learnt.** One page for all of it: each thing the launcher learns from you, how far it is ("12 of 20 unlocks"), and its switch. *Way in:* search `learnt`.
- **What might go.** Of what the launcher shows by itself it counts the days shown, the uses and how often you sent it away. After four weeks the page above, and once a month a row, names what you never use or mostly send away; *leave it out* is yours to tap, *bring back* undoes it.
- **Is this normal.** Steps, charge, screen time and spending now, beside the middle half of your days like this one at this hour. *Way in:* hold the figure › *is this normal?*, or search `normal`. Needs six such days.
- **The cost of a yes.** While you put in an event, the sheet says what it does to the day (free time, the longest stretch, the way, the next event's odds) and it stands broken on the ring. An invitation you have not answered says *invited*: tap it › *what a yes costs*. *Say:* `what would 19:00 for 2 h cost`.
- **A pause in a loop.** After five short visits in a row to the same two or three feeds, chats, videos or games, the next one opened from TN-HUD takes a second longer and says what usually ended such rounds. *Switch:* Settings › Home › Home › A pause in a loop.
- **All figures.** Every figure of a view, a line each. *Way in:* tap the bright view's name. **Settings › Home › Home › Terminal below the ring** makes them the rule (off by default).
- **Two rows put together.** Rain onto the next event says whether you get wet on the way. A pair without a meaning of its own goes to Ask. *Way in:* in the figures, hold a row and drag it onto another.
- **A row carried over apps.** A small live chip; two at most. *Way in:* in the figures, drag a row out of the top, or its menu › *carry it over your apps*. Flick it up to be rid of it.
- **All about it.** Everything the phone has on one event, message or parcel in place of the day: the way, the weather, who comes, tickets, files, notes. *Way in:* open a row › *all about it*.
- **Feasible or not.** Two events too far apart turn red and say by how much; the time to leave is a line. Open tasks stand where they fit; tap one to block the time in the calendar. *Way in:* by itself.
- **How long things take.** Events that come again are timed: a call by when its app was last in front, an event at a place of its own by when you left. After three times the row says "usually 1 h 10", a thin stretch on the ring runs on past the planned end, and free time, the way to the next event and the odds count with it. A meeting in an office you stay in all day can't be timed. *Way in:* by itself; Settings › Home › Home.
- **The day gives way.** While you drag an event, on the thread or round the ring, the tasks laid into the day flow round it: each says the hour it would have, or that it gives way. Nothing is moved until you say so. *Way in:* hold an event and drag it.
- **Knock-on.** When the way to an event runs late, each later event says whether it still holds. *Way in:* by itself.
- **Two events at once.** The row says with which. Your own moves to the next time that fits; for someone else's there is a mail that asks for that time or says you can't come. Nothing moves or is sent before you tap. *Way in:* open the row.
- **Odds.** How likely you are to be in time, from how your trips have varied and how late you really set off, apart for trains, work and the rest, once six of a kind are known. *Way in:* on the row; Settings › Home › Home › Odds.
- **Room to spare.** How many minutes a plan can run over before you are late for the next one, the way taken off: under 45 minutes on the event itself, the tightest among the figures as *spare*. *Way in:* by itself, while Odds is on.
- **Early warning.** From five to noon, the plan of today that most likely goes wrong and the small change that helps most: "leave 10 min earlier for the dentist, 62 % to 91 %". One tap reminds you at that time. *Switch:* Settings › Home › Home › Early warning.
- **What if I leave then.** Connection, events, rain and charge for another departure. *Way in:* drag the mark at now on the ring, search `what if I leave`, or Ask `what if I leave at 8:40`.
- **Work back.** Wake up, eat, get ready, plug in, leave: each with its time. *Way in:* pull an event inward on the ring, or Ask `work back from the dentist`.
- **What now.** What fits into the free time, with its length and why. *Way in:* swipe up in the middle of the ring.
- **Fork the day.** A second version of today to try things in: drag events, compare free time, clashes, rain, charge; keep it or drop it. *Way in:* search `fork the day`.
- **New event.** *Way in:* pull the thread aside at the time you want, hold free time, or type `cal + dentist 14:30 45m` to Ask.
- **Event sheet.** Who comes, the place, *join*, *go*, later by 15 minutes, an hour or a day, delete with undo. *Way in:* tap an event.
- **Things on their way.** A ride, a delivery or a copy that shows progress is a mark on the ring at the time it arrives, and a row that counts down. *Way in:* by itself.
- **Your own rows.** Ask for them in words: `glasses of water, 8 a day`, `days until Norway`, `tea, 4 minutes`, `steps to 8000`. A sum works too: `margin = next - now - way`. *Way in:* Ask.
- **Undo.** Five seconds after a gesture that is hard to put back. *Way in:* tap *undo* near the foot of the screen.
- **The map behind the home.** Streets, rail or a grid, with your paths on it. *Way in:* hold empty space, or search `show the map`. Style: Settings › Home › Header & map.
- **Morning boot.** At the first unlock, a second and a half of the day's numbers. *Way in:* by itself; tap to skip. Settings › Home › Motion.
- **Morning and evening rows.** Before noon the day at a glance; from 19:00 tomorrow; from 20:30 at home the evening shutdown. *Way in:* by themselves.

## Apps and the search bar

- **Apps by letter.** The letters stand along the thread; slide along them and let go on an app, or tap a letter and choose by name. Above them stand the apps you are likely to want now. *Way in:* tap *apps* under the home, or swipe up from the shortcuts.
- **An app held.** Its newest messages, its own shortcuts, how long you used it today, what you usually open after it. *Way in:* hold a name among the apps.
- **Search bar.** Only a line above the keyboard until you type. Finds apps, people, events, files, TN-HUD's pages and actions, Android's settings and the web; the best stands next to the bar and Enter opens it. *Way in:* *apps*, then *search*; or put it on a gesture.
- **Found in three taps.** Before you type, three or four words split everything on the phone: *reach someone*, *get around*, *set or switch*. Each tap leaves a small part, then the letters or the things themselves; what you likely want stands there by name. *Way in:* the search bar, empty. *Switch:* Settings › Home › Home › Found in three taps.
- **What you mean by a few letters.** Whatever you chose twice or more for the same letters, an app, a person, a page or a setting, stands first the next time. *Way in:* by itself.
- **Search that starts ahead.** Before you type, up to three things you usually look for at this place and time stand over the bar. *Way in:* by itself, once you looked for a thing three times.
- **What can be done with a find.** Call or message a person, reply to an app's newest message, use its shortcuts, start the way to an event, share a file. *Way in:* it stands under the best find; hold another one for its own.
- **An app's menu.** Open floating, split screen, pause before opening, limit today, app rules, inspect, rename, hide, uninstall. *Way in:* hold an app in the search results.
- **Hidden apps.** *Way in:* type `hidden`; hold one to show it again.
- **Files.** *Way in:* type a name, or `file tickets` for files only. Documents and downloads need Settings › Security & permissions › Every file.
- **Pins.** What another app puts on the home screen stands among the apps under its own name and can be one of the shortcuts. *Way in:* that app's *Add to home screen*.
- **Direct commands** in the search bar:

| Type | It does |
|---|---|
| `call anna`, `text anna` | Calls or writes |
| `timer 10`, `timer 90 s`, `alarm 7:30` | Samsung Clock |
| `note milk`, `remind keys @home` | A to-do; with `@place` it comes up there |
| `remind ask about the job @anna` | Comes up when that person writes or calls |
| `plan with anna` | A message offering times you are free |
| `12*7`, `5 mi`, `20 c`, `50 usd to sek` | Sums, units, money |
| `$ command` | Runs in Termux; `$` alone lists ready-made ones |
| `ask why is the sky blue` | Ask |
| `escape 5`, `escape off` | A made-up call in five minutes |
| `scene bed`, `scene door`, `scene desk` | A scene, as its NFC tag would |
| `q7 12` | An address in Mannheim's squares, on the map |
| `day yesterday`, `chronicle 3 dec` | That day in the chronicle |
| `quiet evening`, `romantic dinner`, `a walk` | A side quest for that mood |

- **TN-HUD apps.** Every page and action in one list with a field to search. *Way in:* *apps* at the top right of any TN-HUD page, or search `tn-hud apps`.
- **A page's top line.** Its name goes back, then the page's own actions, *find* (words on this page) and *apps*. *Way in:* on every page.
- **App rules.** For one app: 60 or 120 Hz, turning, volume, always floating, screen stays on, other pop-ups wait, no network while open. *Way in:* the app's menu › App rules. Some need Shizuku.
- **Daily limit and pause.** *Way in:* the app's menu › Limit today, or Pause before opening.
- **App inspector.** Permissions with revoke, install dates, today's use, force stop. *Way in:* the app's menu › Inspect.
- **Cold storage.** Apps you rarely use are switched off until you tap them. *Way in:* search `routines`. Needs Shizuku.

## Panel and status bar

- **Panel.** Notifications on the thread, the first one open, the others a line each; brightness, switches and a few words within reach of the thumb. *Way in:* tap the left half of the status bar, drag right on the home, or the *HUD panel* tile. Size and tap area: Settings › Apps & panel › Panel everywhere.
- **Switches.** wifi, bt, dnd, torch, rotate, saver, location, data, dns, airplane, hotspot, nfc, red, switcher, capture, lock, qr. *Way in:* tap in the panel; without Shizuku some open Android's own page.
- **Switches for the moment.** Up to two switches from under *more* that you usually touch at this place and time stand in the first row; the two they replace take their places, all others stay. *Way in:* by itself after three times.
- **Sheets behind switches.** *Way in:* hold the switch.
  - *wifi*: network, band, speed, reconnect, share as a code
  - *bt*: devices with their charge, connect, headphone correction
  - *dnd*: quiet for 30 minutes, 1 or 2 hours, or until the alarm
  - *torch*: five strengths and SOS
- **The phone's readouts.** Battery, memory, storage, network, busiest apps, TN-HUD's own cost. *Way in:* tap *phone* in the panel, or search `sys sheet`.
- **Notification kept for later.** Until a time, or until you are at home or at work. *Way in:* hold a notification in the panel.
- **While it was quiet.** What came in during focus or timed silence, in one card. *Way in:* the panel, after it ends.
- **Playing music.** Track, seek, and where it plays. *Way in:* the panel; tap the output's name to change it.
- **Status bar.** TN-HUD's own clock, icons and a live slot for a timer, a track or a call. *Way in:* Settings › Apps & panel › Status bar. To replace Samsung's: Settings › System › One UI takeovers (off by default, needs Shizuku).
- **Android tiles.** *HUD panel*, *Ask*, *HUD launcher*, *Privacy Shield*. *Way in:* the edit page of Android's quick settings.

## Thread over apps, the switcher

- **The thread over an app.** Tap or pull the thin line at the right edge. Above the finger stands what fits this screen: a code, a time to meet, an address, a link, a number, answers to the chat. Below are the open apps. The screen is read once per pull, on the phone, never in password or banking apps. *Switch:* Settings › Apps & panel › Panel everywhere › Thread over apps.
- **Switcher.** Slide along and let go on an app. *Way in:* the thread, a sideways swipe on the status bar, or swipe up and hold (Settings › System › One UI takeovers, off by default).
- **In the switcher.** Pull an app sideways to close it (four seconds to take it back); hold it for back to it, side by side, in a window, close, and its workspace.
- **Pairs.** Two apps you hop between stand together. *Switch:* Settings › Apps & panel › Switcher.
- **Workspaces.** Open apps you use together stand on one branch with a name. *Way in:* in the switcher, tap the branch's name to open, close or keep them all. A kept one stays when its apps are closed.
- **Pick a region.** Draw a box on any screen: copy its text, translate, ask, copy or share the picture; hold the box to drag it into the app below; touch instead of drawing to take a colour. *Way in:* *region* in the thread over an app, search `pick a region`, or a gesture.
- **Drag text out.** A held find of the thread can be dropped into another app. *Way in:* hold it, then pull.
- **Floating window.** *Way in:* an app's menu › Open floating, or Ask `float maps`.

## Pop-ups and notifications

- **Pop-ups at a pause.** While you are in the middle of something in an app, pop-ups that aren't urgent wait until you go to another app or home, unlock, get up, or ten minutes have passed; three or more come as one card. Learnt from the ones you act on when they break in. Messages wait only from people whose pop-ups you mostly let go. Calls, alarms, codes and important people always come at once, and the panel has everything at once. *Say:* `pauses`, `what waited today`. *Switch:* Settings › Notifications › Busy & quiet › Pop-ups at a pause.
- **Pop-ups on the thread.** A notification comes down as a row: when, who, what, and what can be done. Replies are typed in place. *Way in:* by itself; gestures above. To replace Samsung's: Settings › System › One UI takeovers › Notification pop-ups (off by default).
- **What is offered.** Copy the code, reply, call back, the way to an address, a flight, pay a bill, join, make it a task, explain, mute for an hour. *Way in:* open the row on the home or in the pop-up.
- **Unified inbox.** WhatsApp, Telegram, Signal, mail and missed calls, a line per person, with reply. *Way in:* search `inbox`.
- **Notification history.** Seven days, searchable, on the phone only. *Way in:* search `history`, or Ask `search notifications for dentist`. `forget notification history` empties it. Throw the list and it steps back as it goes faster: messages, the hours with how many and from where, the days. A tap opens a message in full, to copy it, put it in today's note or see only that app.
- **Told as stories.** The last day's messages gathered by what they are about, across apps and people: the dinner, the parcel, the review. Slide from every message to two stories, tap one to open it. *Way in:* search `stories`, the word at the top of the notification history, or Ask `what is going on today`.
- **Short first.** A long text opens with the sentences that carry it, in its own words; slide for more, tap a gap for what is left out. *Way in:* share a text to Ask › *short first*; copy one and say `short version`; a long message opened in the notification history.
- **Who is waiting.** In the open *chats* row and the inbox a line under a chat shows how long they have waited, by how you usually answer that person: from half of it on, full and orange when longer than four of five of your answers took. Needs four answers. *Way in:* by itself.
- **Where to jump in.** In the inbox a chat of four or more unanswered messages has a profile: a stroke for each message, as high as it wants something of you (a question, a time). The highest is read out; slide along it for the others. *Way in:* search `inbox`.
- **Questions still open.** A question someone asked you, still open after a day, comes back once with *reply* and *answered*. *Way in:* by itself; Settings › Notifications › Cards & pop-ups.
- **Waiting for an answer.** A question you asked in a chat of two that has no answer after two days comes back once, with *ask again* and *drop it*. Any message from them, or another from you, closes it. *Way in:* by itself. It knows what you send from TN-HUD or write with its keyboard. *Switch:* Settings › Notifications › Cards & pop-ups.
- **Messages begun.** One you began with TN-HUD's keyboard and didn't send stands on the thread after ten minutes, until the next day. *Way in:* tap it: WhatsApp opens with the text in it, for another app the text is copied. *Switch:* the same card.
- **Send later.** At a time, or when you are home or at work. It goes out as an answer to their message; if that is gone, or they have written since, nothing is sent and a notification opens the chat with your text. *Way in:* *later* next to *send* in the panel, the inbox and the reply sheet; hold *send* in a pop-up; or Ask `send Mia at 8:00: happy birthday`, `text Tom when I'm at home: …`. It waits as a row with *send now* and *drop it*.
- **It learns from you.** Apps you open first stand first; what you always swipe away stops popping up, by sender, place and part of the day (every tenth comes all the same, so a wrong guess can show; a person only after eight of their own swiped away); likely noise folds at the bottom. *Switch:* Settings › Notifications › Cards & pop-ups.
- **An allowance for each app.** A pop-up is paid for from its app's purse and comes in full, in one line or as a mark by what is left. Opening one fills the purse, swiping one away does not. People, calls, alarms, routes and codes always come in full; pull a small one down for all of it. *Switch:* Settings › Notifications › Busy & quiet › An allowance for each app.
- **VIP.** Someone's messages stand at the top and come through. *Way in:* unified inbox.
- **Held back while busy.** In a meeting, walking or driving, what isn't a message, a call or urgent waits and comes as one card. *Switch:* Settings › Notifications › Busy & quiet.
- **Held until an hour.** One app's pop-ups, or one person's, wait each day until an hour you name and then come as one card. They stay in the panel and keep their sound; calls and alarms still come. *Say:* `hold teams until 12:00`, `holds`, `release teams`. Needs TN-HUD's own pop-ups.
- **Contracts.** `on the train, only VIPs and delays get through`, `for 2 hours, only calls get through`. *Way in:* Ask; `contract off` ends it.
- **Only urgent while you focus.** The model reads messages and lets urgent ones through with three long buzzes. *Needs:* Ask.
- **Plans, English, promises.** A message with a time gets a chip for the calendar; one in another language gets an English line; a promise you make is kept as a reminder. *Needs:* Ask; switches in Settings › Ask & learning.
- **The night's messages.** From four to eleven, a line per person. *Way in:* by itself on the home. *Needs:* Ask.
- **A vibration for each kind of app.** *Way in:* Settings › Notifications › Feel and history.
- **Live Updates.** Kitchen timers, focus and the time to leave count down in Android's status bar and Samsung's Now Bar. *Switch:* Settings › Places & outdoors › Places.

## Lock screen

- **The home on the lock.** The same thread, view and figures; who wrote stays hidden unless you allow names. *Way in:* wake the phone. *Setup:* Settings › Lock screen.
- **The likely reason leads.** The lock puts first what you most likely picked the phone up for: who wrote, the departures at a stop, the first event in the morning. Learnt from the first app you open after unlocking; a plain rule stands in for the first twenty unlocks. *Switch:* Settings › Lock screen › Lead with the likely reason.
- **Another view.** *Way in:* swipe sideways; it holds for two minutes.
- **A row's details.** *Way in:* tap the row; a second tap opens it after the unlock.
- **Unlock.** *Way in:* swipe up anywhere.
- **The new notification.** Swipe it up to dismiss, down to snooze; hold it to mute, snooze or mark read.
- **Music.** The words under the track act at once; a finger along its line seeks. Lyrics run along with the song.
- **Owner card.** For whoever finds the phone. *Way in:* hold the date; text in Settings › Lock screen.
- **Situations.** Navigating, a running timer, a stop with its departures, a meeting, the night: each changes what leads. *Way in:* by itself.
- **The moon by the date.** The lit edge of the moon as one thin curve, tilted as it stands in your sky; dimmer while it is below the horizon. *Switch:* Settings › Look › Colour.
- **Double exposure.** Today's way over that of the same weekday a week ago, faint behind the lock, on days you have been out for more than a kilometre and a half. In place of the ridgelines. *Switch:* Settings › Look › Colour.
- **The charge as a coat.** While the phone charges, a pattern like a leopard's or a coral's grows faintly behind the lock, another each day, as far as the battery is full. *Switch:* Settings › Look › Colour.
- **Music behind the lock.** While music plays, the faint field behind the lock is the figure sand would draw on a plate that sounds with it; it moves on every twenty seconds. *Switch:* Settings › Look › Colour.
- **Background.** The hills around you as ridgelines, or a faint field drawn from the day. *Switch:* Settings › Lock screen.
- **Failed unlocks.** Notes failed attempts (off by default). *Switch:* Settings › Lock screen › Layout.

## Screen saver

- **While charging.** At night a dim clock with the alarm, the sleep you would get and tomorrow's first event; by day a desk with what is next. *Way in:* Android's screen saver setting › TN-HUD; also Settings › System › TN-HUD screen saver.
- **Gestures.** Tap for full brightness for ten seconds, swipe sideways for another face, swipe up to leave.
- **Faces.** *Nightstand & desk*, *Life* (each notification drops a glider; tap to drop one), *Paths* (three searches race home over your own streets; tap for another), *Plant* (it grows through the night until the alarm; its crown has the shape of the day before, the morning at the left, the evening at the right), *Circles* (one of your walks drawn by circles turning on circles, more of them each round; tap for another walk), *Movement* (the wheels of a mechanical watch with the right number of teeth, on time; its mainspring is as tight as the battery is full; tap for a tourbillon, whose cage carries the escapement round once a minute).

## Calls and people

- **Call screen on the thread.** When, who and what is known of them: the last call, open questions, notes. *in 30 min*, *in 1 h* and, for strangers, *block* stand at the foot; in the call mute, speaker, keypad, hold, add and *end*. *Way in:* Settings › Devices & calls › Phone & calls › TN-HUD as the phone app (off by default). With another phone app: Call screen on the thread (off by default).
- **Dialler.** Keypad with T9 names, recent calls, contacts. *Way in:* the first shortcut, or search `phone`.
- **Dossier.** Calls, messages, how often you are in touch, birthday, next events together, notes, gift ideas, what they eat, their buzz. *Way in:* tap a person in the dialler's contacts, or Ask `dossier anna`.
- **Numbers you keep refusing.** Labelled, silenced or declined. *Way in:* Settings › Devices & calls › Phone & calls.
- **Blocked numbers.** Android's own list. *Way in:* *block* on the call screen, or the dialler.
- **Escape call.** A made-up call with your ringtone. *Way in:* search `escape 5` or `escape 5 mum`.
- **Groups.** Your own, separate from Google's. *Way in:* a dossier › groups.
- **Gift ideas.** What someone says they would love, brought up a week before their birthday. *Way in:* the dossier. *Needs:* Ask.
- **Postcard.** A trip's photo and a few lines, sent to someone. *Way in:* search `postcard`, or share a photo › Postcard.

## Volume, keys and movements

- **Volume on the thread.** Slide along it; tap the words for music, ringing, alarm, call and Ask; tap a name to silence it. *Way in:* the volume keys, after Settings › System › One UI takeovers › Volume on the thread (off by default).
- **Sliders with a memory.** Brightness and the volumes grow a soft notch where you stopped twice or more, at each place its own; near one the finger is drawn in, between them it moves freely. *Switch:* Settings › Home › Home › Sliders with a memory.
- **Voice from anywhere.** *Way in:* hold both volume keys. *Switch:* Settings › Look › Behaviour.
- **Time by touch.** Long pulses for the hours, short ones for the quarters. *Way in:* volume down twice with the screen off, after Settings › Devices & calls › Watch (off by default, needs Shizuku).
- **Flip to quiet.** With a ledger of the time face down; five minutes or more count as focus. *Switch:* Settings › Notifications › Busy & quiet.
- **Pocket.** Touches on the lock screen are ignored and pop-ups wait. *Switch:* Settings › Devices & calls › Sensors.
- **Desk lift.** Lifting the phone from the table shows a glance (off by default). *Way in:* search `routines`.
- **S Pen sheet.** *Way in:* pull out the pen. *Switch:* Settings › System › One UI takeovers.
- **NFC tags.** A sticker for a scene, a page or an action. *Way in:* Settings › Home › Gestures › Write a tag.
- **Power sheet.** Lock, screen off, 60/120 Hz, travel mode, clear caches, restart. *Way in:* search `power`. Needs Shizuku.

## Ask

Ask runs a language model on the phone (Gemma 4 E2B). Nothing you ask leaves the phone unless you ask for something from the web. It is *off by default*: Settings › Ask & learning › On-device model.

**Ways in**

1. Tap *ask* under the home, or hold the middle of the ring.
2. Hold both volume keys, from any app.
3. The side key or an earbud, once Ask is Android's assistant: Settings › Ask & learning › On-device model. Over an app it can then read that screen, only when called.
4. The *Ask* tile in quick settings.
5. Search `ask …`.
6. Mark text in any app › *Ask GHOST*, or share text to TN-HUD.

**What it does**

- **For now.** Before you type, what you usually ask at this hour. *Way in:* open Ask.
- **Answers about your days.** Walks, sleep, weather, calendar, free time, spending, parcels. *Say:* `how far did I walk last week`, `can I fit the bank before dinner`.
- **Remembers the phone.** Eighteen sources from to-dos and contacts to your Obsidian vault; the answer names its source and *helped* / *not this* teach it. *Say:* `rag sources`, `rag off tasks`, `rag forget`.
- **Does things.** Timers, alarms, events, calls, messages, directions, music, volume, apps. What sends or changes something waits for a tap, or for three shakes of the phone. *Say:* `timer 10 minutes then play something calm`.
- **This screen.** *Say, over an app:* `add this`, `where is this`, `call them`, `summarise this screen`.
- **Web and places nearby.** *Say:* `search the web for …`, `which pharmacies are open`.
- **Watches a page.** *Say:* `watch https://… price under 900`; `watches`; `stop watching 2`.
- **Finds a time.** *Say:* `find 45 minutes for the dentist this week`, then `book the second`.
- **Day replay.** Where you were and what you used, 14 days. *Say:* `what was I doing tuesday around 3`, `where did I see the invoice`.
- **Questions across sources.** One part names a moment, the other asks what was around it. *Say:* `who was I with when I was at the dentist`, `what was playing on the walk after the concert`, `how much did I spend on the day I met Mia`, `when was the last time I was climbing`; and over all days `how do I sleep after climbing`, `how much do I spend on days with Mia`. The answer names the moment it took and where from. A payment only knows the shop, not what you bought.
- **What a yes costs.** For an evening to come: when evenings like it ended, when you were home, what you paid, how much less you slept, and how many evenings that rests on (three at least, sixty days back). *Say:* `what would dinner on friday cost me`; or open the event and tap it again for *all about it*.
- **Days like this one.** The three days most like today by calendar, sleep and weather, and how they went. *Say:* `days like this`. Or drag the ring into the hours to come: a faint line inside it for each of the three shows when you were out. Needs 14 days.
- **What pulled you in.** The long scrolls of the last week (ten minutes or more in the feeds), each traced back to the notification that started it, or to you. *Say:* `what pulled me in`. *Needs:* usage access.
- **What could have waited.** Holding an app's pop-ups until 9:00, 12:00 or 18:00, tried on the notifications of your last days: how many fewer, and how many you went to at once. *Say:* `what should I hold`. The best one also comes as a row on Sunday from 18:00. *Switch:* Settings › Notifications › Cards & pop-ups › A look back on Sunday.
- **The moment of a photo.** The home turns to the hour a photo was taken: where you were, the event, who called and wrote, what played, what you paid. *Way in:* share a photo › TN-HUD moment; hold a picture in the search bar › the moment; or say `the moment of my last photo`. Back closes it.
- **Shows a day on the ring.** *Say:* `show yesterday`, `show the day I walked most`.
- **Why.** *Say:* `why is my battery draining`, `why is my phone hot`, `why didn't I get anything from Anna`.
- **Fix it.** Checks what TN-HUD depends on and repairs or names it. *Say:* `fix it`, `doctor`, `self test`.
- **Last until.** TN-HUD's own parts rest, the dearest first, so that the charge holds. *Say:* `the phone lasts until 22:00`.
- **Rules.** *Say:* `when I plug in, wind down`, `when my earbuds connect, morning radio`; `triggers` lists them, `remove trigger 2` removes one. Each is first run on the last 14 days: Ask says how often it would have run, and asks before keeping one that would have run during an event, at night or many times a day. `test rule 2` does the same for one you have. Ask also proposes a rule when it sees you do the same thing three times.
- **Rules on what is expected.** The time is that of today's forecast, so it moves with the day; once a day, and only when the forecast is sure enough. *Say:* `15 minutes before I usually leave work, show my trains`, `30 minutes before I usually go to bed, extra dim`, `an hour before I usually get home, tell me`, `when I start winding down, extra dim`. Leaving and arriving need about a week of your days.
- **Rules on more than the phone.** *Say:* `when I walk 5 km, …`, `when I run 10 km, …`, `when I am in bed before 23:00, …` (told the next morning, when you pick the phone up), `when ntfy backup says failed, …`. What a rule can also do: `tell me` (a notification, with your own words after it if you like), `tell my pc good night`, `tick read` (a plug-in).
- **Plug-ins of other apps.** What another app does for a rule, by the standard of Tasker and Locale: Loop Habit Tracker ticks a habit. *Way in:* Ask `add plug-in`, or search `add plug-in`; then `when I walk 5 km, tick read`. `plug-ins` lists them, `run plug-in 1` tries one, `remove plug-in 1` removes it. Needs that app.
- **In Samsung's routines.** Actions you choose can be set off by a Samsung routine, with its times, places and conditions. *Way in:* search `routines` › For Samsung's routines › Offer an action (one of TN-HUD's, a macro, a plug-in, or your own words such as `tell my pc good night`); then in Samsung's Modes and Routines: Then › Apps › Open an app or do an app action › TN-HUD. Up to eleven. Needs Samsung's app switched on: TN-HUD's debloat list had it off until version 683; the same page switches it on again.
- **A Samsung routine by a sentence.** Samsung's app opens with the routine filled in; it exists once you save it there. *Say:* `make a routine: on weekdays at 22:30 if I'm at home, wind down`, `make a routine: 30 minutes before sunset, dark mode`, `routine: when I leave work after 17:00, tell my pc left work`. It can have a time, sunrise or sunset, a span of hours, days, a place TN-HUD knows and charging; and do what a rule can, open an app, Do Not Disturb, dark mode, Wi-Fi. Samsung leaves an app action (one of TN-HUD's, or an app opened) empty when a routine comes from outside: tap Edit there and choose it, Ask says which. Anything else is added in Samsung's editor.
- **Macros by label.** *Say:* `learn this`, use the app, then `done, call it order coffee`; later `replay order coffee`. Never records password fields or banking apps.
- **Macros by touch.** *Say:* `record macro bedtime`, `stop recording`, `run macro bedtime`. Needs Shizuku.
- **Trial.** An experiment on yourself over 28 days, days dealt at random. *Say:* `does no phone after 22:00 help me sleep`.
- **What moves with what.** Links across 60 days that hold up. *Way in:* search `what moves with what`.
- **Brain dump.** Say everything; it is sorted into shopping, tasks, events, people, bills and notes, and you tick what is right. *Way in:* search `brain dump`.
- **Language.** Flash cards from your own notifications, and a role-play with corrections. *Way in:* search `vocab` or `spar`. Language: Settings › Ask & learning › On-device model.
- **Morning radio.** A minute read aloud when headphones connect in the morning. *Way in:* by itself, or search `radio`.
- **Whisper mode.** Three faint taps and the first line instead of a voice; by itself when the ringer is off. *Way in:* search `whisper`.
- **Writes and reads for you.** *Say:* `draft reply to anna`, `triage inbox`, `summarise clipboard`, `prep next meeting`.
- **Ask Claude instead.** Hands the question to the Claude app. *Way in:* under an answer, or `ask Claude …`.
- **Commands**, after a Linux shell's: a word, an answer at once, without the model. `routines`, `alarms`, `chats` (the last five; `chats 10`), `ignored` (swiped away or cleared unopened; noted for a week), `last 10 whatsapp`, `missed`, `who`, `top`, `df`, `mem`, `uptime`, `cal`, `sum` (all of it in a few lines). `sum chats`, `sum ignored` and `sum day` are read by the on-device model. `man` lists them. Sentences work too: `show me my last 5 ignored notifications`.
- **What can you do** lists all this on the phone.

## Keyboard

*Way in:* Settings › Apps & panel › Keyboard, then choose it in Android. Hold the emoji key to go back to the last keyboard, or use *keys* in the phone's readouts.

- **Layouts.** English, German and Polish, accents on a long press; the top row gives digits on a long press. *Way in:* hold the space bar for the next language; slide along it to move the cursor.
- **Passwords and codes.** Google Password Manager, or the one you chose, shows its logins in the strip. *Way in:* tap the login field.
- **Words.** Your own, the lists and what usually follows; the language changes by itself after two words. Never learnt from password fields.
- **Rewrite.** The *ASK* chip rewrites the sentence before the cursor, with undo. *Needs:* Ask.
- **Answers from the phone.** When the chat asks when, where or whether you are free, the strip offers it. *Way in:* tap the chip, or *DRAFT* for a whole reply.
- **Sums, units, dates, money.** `=12*7`, `5 km in miles`, `today + 14d`, `18:00 cet to est`, `45 usd to eur`. *Way in:* type it, tap the chip.
- **Snippets.** `;date`, `;time`, `;now` and your own. *Way in:* Ask `snip addr Main Street 1`, then type `;addr`; `snips`, `unsnip addr`.
- **Clipboard.** The last 30, pinned ones stay, codes go after 90 seconds. *Way in:* the clipboard in the strip, or Ask `clip`.
- **Dictation.** On the phone only. *Way in:* the microphone in the strip.
- **Autocorrect** is off by default; backspace right after takes a correction back. It goes by which keys lie next to each other, how common a word is and what stands before it.
- **Keys that fit your thumbs.** The keyboard learns where you really hit each letter; near the edge of a key the letter that fits better counts, also by how the word may go on. Only an average per letter is kept; never in password fields. *Switch:* Settings › Apps & panel › Keyboard › Keys that fit your thumbs.

## Days, plans and errands

- **Tasks.** One list on the home, in Ask and in search. *Way in:* `note milk`, `remind keys @home`; tick on the home.
- **Daily brief.** Today, gaps, weather, tasks, important messages. *Way in:* search `brief`.
- **Week ahead.** *Way in:* search `week ahead`; by itself on Sunday from 17:00.
- **The week, solved.** Your open tasks laid over the free time of seven days: the first due first, where you usually do such things, three hours a day at most, and what gives way with why. One tap puts them in the calendar, another takes them out again. *Way in:* search `solve`.
- **Make me an hour.** Time on a full day: up to three ways to have it, the least trouble first, each with what has to move. *Do it* keeps the time free and moves your own events; for someone else's there is a mail to send; one tap puts it all back. Repeating events never move. *Way in:* search `hour`, or Ask `make me an hour this afternoon`, `find 90 min tomorrow morning`.
- **Best hour for it.** Up to three times that suit a thing, each with why: your own hours, the rain, whether you are out anyway. *Say:* `best hour for a run`, `when should I call the plumber`; or a task's *best hour*.
- **Weekend plan.** A dry walk, dinner, someone to ask. *Way in:* search `weekend`; by itself on Friday.
- **Trip and packing.** *Way in:* search `trip`. With it: flight mode by itself, what is out of the window, a jet-lag plan (Settings › Days & notes › Days & plans).
- **Side quests.** A place near you that you have never been to, one a week. *Way in:* search `side quests`, or a mood such as `quiet evening`.
- **Errands.** The quickest walk to every errand while it is open. *Way in:* search `errands`.
- **Shopping list.** Fills from messages, comes up at the shop, in the order of its aisles. *Way in:* search `shopping list`, or Ask `we need milk and eggs`.
- **Bills, spending, returns, parcels.** Read from notifications on the phone. *Way in:* rows on the home; Ask `what did I spend this week`. Switches: Settings › Days & notes › Everyday.
- **Month's end.** Where this month's spending is likely to land, as a range, from what is paid, bills to come and your own last weeks, and what pushes it up. Needs 14 days of payments. *Way in:* search `month`, or Ask `month's end`.
- **Smart alarm.** Rings earlier for snow, rain or an early event, at most 45 minutes, and says so the night before. *Switch:* Settings › Days & notes › Days & plans.
- **Chronicle.** Any day as one page: paths, people, photos, events; plays back in 20 seconds. *Way in:* search `chronicle`; swipe sideways for another day.
- **Year in pixels.** *Way in:* search `year`.
- **Insights.** Privacy, places, phone and habits. *Way in:* search `insights`.
- **How good the guesses are.** *Way in:* search `report card`.
- **World clocks.** *Way in:* Ask `tz add oslo`, `tz rm oslo`.

## Focus, quiet and modes

- **Focus.** Do Not Disturb with the feeds hidden; scrolling apps are covered. *Way in:* search `focus`, or Ask `focus 50`, `focus 25+5`, `focus off`.
- **Modes.** Deep work, commute, home evening, photo walk, travel, nightstand: view, quiet, screen rate and lock together. *Way in:* search `hud modes`, or Ask `deep work`, `mode off`.
- **Scenes.** Bedside, front door, desk. *Way in:* their NFC tag, or search `scene bed`.
- **Timed silence.** *Way in:* hold *dnd* in the panel.
- **Set hours.** Focus or quiet at fixed times on chosen days. *Way in:* search `routines`.
- **Quiet by itself.** In a cinema, theatre, church or library; at places where you always silence the phone. *Switch:* Settings › Notifications › Busy & quiet.
- **Wind down.** A minute of slow breathing, then night mode until morning. *Way in:* search `wind down`.
- **Budgets and nudges.** Minutes a day for each kind of app; a note after half an hour of scrolling. *Way in:* Settings › Days & notes › Notes & screen time.
- **Pacer.** Vibrates your cadence or intervals with the screen off. *Way in:* search `pacer`.
- **Stay awake, sleep timer.** *Way in:* Ask `awake 30m`, `sleep 20m`.

## Places, paths and weather

- **Home, work and named places.** Each with its ringer, view and lock. *Way in:* Settings › Places & outdoors › Places; otherwise learnt.
- **Departures.** The nearest stop, the usual one before you leave, only lines that go your way once a destination is set. Norway (Entur), Germany (EFA), and through Transitous Poland and most of Europe, wherever there is open timetable data. An event with a place in the next three hours is the destination by itself; home or work only when they are within 100 km. *Way in:* by itself on the home and lock; Ask `next train`, `db mannheim`. The walk to the stop is worked out with your own pace once twenty stretches are known, and "leave in 6 min" with the pace nine of your walks in ten reach.
- **More Wi-Fis and addresses.** Home and work can have several (a second home, the office's other network), and a Wi-Fi can be only trusted: then "open Wi-Fi without VPN" is no issue there. *Way in:* Settings › Places › More Wi-Fis and addresses. Also hold the Wi-Fi tile › *Trust this Wi-Fi*. *Say:* `trust this wifi`, `add this wifi to known wifis`, `this wifi is home`, `wifi CabinNet is home`, `add Main street 5, Krakow as home`, `trusted`, `forget trusted 1`.
- **When to leave.** *Way in:* a line on the thread and a notification; Settings › Places & outdoors › Places.
- **Paths.** Walks, runs and rides on a dark map, climbing, share as GPX. *Way in:* search `paths`; swipe sideways for earlier weeks. Recorded by themselves.
- **Turn back by.** When to turn round to be home before dark. *Way in:* by itself on a walk.
- **Buzz guidance.** Walk with the phone in your pocket: two short left, one long right, three short behind you. *Way in:* search `buzz me home`, or share a place › Buzz me there.
- **Peak finder.** *Way in:* search `peak finder`, hold the phone up.
- **Summits, max square, isochrones, signal map, room sense, area scan.** *Way in:* search each by its name.
- **Sun and moon lines.** *Way in:* search `sun & moon lines`, or share a place › Sun & moon line-ups.
- **Weather and sky.** Rain to the minute, warnings, aurora, satellites, golden hour. *Way in:* the WORLD view. Alerts: Settings › Notifications › Alerts.
- **Stories and photo walk.** The article about the place you pass; a loop through places worth a photo. *Way in:* by themselves while you walk.

## Photos

- **Photo Assist.** The film recipe for the light outside, your own recipes, calculators, the week's assignment, firmware for the X-T50. *Way in:* search `photo assist`; tabs along the top.
- **Light meter.** *Way in:* search `light meter`.
- **Stars tonight.** *Way in:* search `stars tonight`.
- **Where each photo was taken.** Writes the place into the camera's pictures, after Android asks. *Switch:* Settings › Places & outdoors › Photo Assist.
- **Photo frame.** *Way in:* share a photo to it, or search `photo frame`.
- **Sums for the camera.** *Way in:* Ask `dof 23 8`, `nd 1/125 10`, `npf 16 1.4`, `tl 24 15 4`, `sunpath`.

## Kitchen

*Way in:* search `kitchen`, or share a recipe's page › Kitchen deck.

- **Recipes.** Scaled to your servings, what is missing goes on the list, one step at a time with timers to tap.
- **Groceries and pantry.** What is there, until when, and what to cook from it. *Way in:* search `groceries`.
- **Dinner countdown.** Dishes and a time to serve, worked backwards; what guests can't eat is flagged.
- **Ferments.** Sourdough, kimchi, kombucha and more, with their checks. *Way in:* search `ferments`.
- **In season and markets.** *Way in:* on the kitchen page.

## Music and games

- **Music library.** Covers, spellings, duplicates, gaps. *Way in:* search `music library`.
- **Music terrain.** Your library as land; draw a path and it becomes a playlist. *Way in:* search `music terrain`.
- **Rewind.** What you play, and albums to rediscover. *Way in:* search `rewind`.
- **Mixes.** *Say:* `mix for a rainy sunday`, `what mixes with this`, `walking mix`, `setlist 20`. The last three need `analyse my music` once.
- **Game night.** *Way in:* search `game night`; needs a BoardGameGeek account.
- **Backlog roulette.** *Way in:* search `backlog roulette`; needs a Steam key.

## Devices

- **Batteries and carry check.** Says when something you always carry stays behind. *Switch:* Settings › Devices & calls › Devices.
- **Headphone correction.** *Say:* `headphone eq on`. *Way in:* also hold *bt* in the panel.
- **Messages in your ears.** With headphones on and the screen off. *Switch:* Settings › Devices & calls › Headphones.
- **Watch accuracy.** Tap when the second hand reaches 12. *Way in:* search `watch accuracy`.
- **Galaxy Watch.** A watch face and a small app with the phone's state, find-my-phone and the camera's shutter. *Way in:* `watch/watch6-setup.sh` in the repository; the bridge is in search `routines`.
- **Battery page.** Watts, volts, heat, and stop at 80 %. *Way in:* search `battery`; or hold the charge at the top of the panel. The stop needs Shizuku.

## Privacy and security

- **Security row.** What is wrong now, worst first. *Way in:* the OPS view; Settings › Security & permissions › Security.
- **Access audit.** Which apps can read your screen or notifications or draw over apps. *Way in:* search `access audit`.
- **Social kill switch.** Takes location, camera, microphone, clipboard and background from social apps. *Way in:* search `social kill switch`, or the *Privacy Shield* tile; `restore social apps` undoes it. Needs Shizuku.
- **For ten minutes only.** *Say:* `allow instagram camera for 10 min`. Needs Shizuku.
- **One app's network.** *Say:* `block spotify's network`, `unblock spotify`. Needs Shizuku.
- **Ad Shield.** *Way in:* search `ad shield`. DNS alone: Ask `dns adguard`, `dns auto`, `dns off`.
- **Breached password check.** Five characters of the hash leave the phone. *Way in:* search `breached password check`.
- **Names on the lock, privacy mask.** *Switch:* Settings › Lock screen › Layout.
- **QR and ticket wallet.** *Way in:* *qr* in the panel, or search `qr`.

## Shizuku, Termux and scripts

- **One UI takeovers.** Status bar, panel, pop-ups, switcher, swipe up and hold, volume. All off by default; one button gives everything back. *Way in:* Settings › System › One UI takeovers.
- **Debloat.** Switches off telemetry, ad services, Bixby and AR; nothing is removed. *Way in:* Settings › System › Debloat.
- **Travel mode.** DNS off for captive portals, 60 Hz, battery saver. *Way in:* Ask `travel`, or search `power`.
- **Termux.** *Way in:* type `$` in the search bar.
- **Scripts.** The command `tnhud` in Termux: `state`, `rows`, `day`, `actions`, `run ID`, `ask`, `say`, `toast`, `put`, `drop`, `mine`, `wait EVENT`, `listen`, `events`. *Way in:* Settings › Backup & about › Scripts › Set up in Termux (off by default); `tnhud help` explains each.
- **Rules as a file.** `phone/Rules.md` in the vault holds your rules, editable on the PC. *Switch:* Settings › Days & notes › Notes & screen time › Rules in the vault (off by default).
- **University server.** Read-only. *Say:* `is the sweep done`, `how much GPU is free`. Needs its key set up in the settings.

## Obsidian and the PC

*Needs:* Termux with the vault synced; `tools/obsidian-phone` in the repository sets it up.

- **Notes, tasks and shopping** land in the vault's `phone/` folder. *Switch:* Settings › Days & notes › Notes & screen time.
- **Into today's note.** *Way in:* Ask `daily <text>`, search `voice to obsidian daily`, or share text › TN-HUD Obsidian daily.
- **Scratchpad.** A note over any app. *Way in:* search `scratchpad`, or Ask `pad`.
- **Search and read notes.** *Say:* `what did I write about sourdough`, `obs read <note>`.
- **The vault in the past.** *Say:* `what was on my todo list on 1 december`, `what changed in my todos since monday`.
- **Papers.** A literature note from an arXiv number or DOI. *Way in:* Ask `paper 2301.00001`.
- **To the PC.** *Say:* `send this to my pc`, `note to pc: buy cable`; or search `send clipboard to pc`. Goes through the vault, or at once by ntfy when that is set up.
- **Files to the PC.** *Say:* `send the last photo to my pc`, `send the last 3 screenshots to my pc`, `send the last download to my pc`, `send file budget to my pc`; or hold a file in the search bar › to the PC. LocalSend opens with them loaded; tap the PC there. Needs LocalSend on both.
- **Messages from scripts and the PC (ntfy).** What is sent to a topic you follow in the ntfy app stands on the thread, one row to a topic, and can start a rule; one of low priority shows no row. *Way in:* Ask `ntfy setup` makes a topic for each way and copies the PC's two commands; `ntfy` shows the last messages, `ntfy off` stops it, `ntfy server https://…` for your own. Needs the ntfy app. *Switch:* Settings › Notifications › Cards & pop-ups › ntfy messages.
- **A command on the PC.** *Say:* `run on my pc: git pull`; only commands on its own list run. Needs `tools/pcbus`.
- **The home in a terminal.** *Way in:* Settings › Backup & about › Home on your PC (off by default) and `tools/tnhome`.
- **Shares.** From any app: shopping list, task, Obsidian note, Obsidian daily, full note, read later, clean URL. *Way in:* that app's *Share*.

## Look, sound and motion

- **Accent, clock size, density.** *Way in:* Settings › Look.
- **Colours follow** the music, the sun and the situation. *Switch:* Settings › Look › Colour.
- **Colours of your own day.** The ring and the thread take their colours from where you usually are at each hour: asleep blue, up at home yellow, at work light blue, out orange, home in the evening violet, mixed as your days mix them. A trip, days off and weeks at home shift them and the accent a little. *Way in:* by itself after five such days. *Switch:* Settings › Look › Colour › Colours of your own day.
- **The past as fine strokes.** What is over of the ring is fine strokes, close and long where much was going on, wide and short where little. Each evening looks different. *Switch:* Settings › Look › Colour.
- **Calm on a full day.** The more is left to do, the less colour; only the next thing keeps its own. On a free day the times take their hour's colour. *Switch:* Settings › Look › Colour.
- **Strength by the light.** The home is stronger in the sun and softer in the dark; at night also by how long you usually look. *Switch:* Settings › Look › Colour.
- **Sure is sharp.** The less likely a guess, the softer its letters; it firms up as it becomes certain. *Way in:* by itself.
- **The clock's weight and the light's pace.** The clock is thin by day and heavier in the dark. The light runs down the thread more often before you leave, seldom in the last two hours before bed. *Way in:* by itself.
- **Rows that settle.** The room that is left goes between the rows, more where more time lies between them, so free hours open up; when not all fit, the last one in sight ends at the foot instead of being cut. As the home opens they begin nearer to their times, push each other apart and come to rest. *Way in:* by itself; Reduce motion leaves the movement out.
- **Apps told apart.** Two apps with notifications at the same time never have the same colour: the one known for less long takes another of the palette and keeps it. *Switch:* Settings › Look › Colour.
- **Ink that dries.** *chats* stands in the colour of the app that wrote last and dries to plain text at the pace you usually answer that person. *Way in:* by itself.
- **A tone for the day.** The unlock's sound is a short tune in the ringtones' key, another each day, longer on a full one. *Needs:* Settings › Look › Haptics & sounds › Sounds.
- **Digits that flow.** When the minute changes, the points of the old digit's outline move into the new one by the shortest way. *Way in:* by itself on the home; Reduce motion leaves it out.
- **Rows that travel.** From one view to another each row goes to the place of the one it is most like; only what is new appears. *Way in:* by itself.
- **From watches.** In the ring's last hour the mark steps on once a minute like a hand driven by an escapement: on, a little too far, back.
- **In focus.** A row you hold is sharp, the others blur the further away they stand, as a lens has it. *Way in:* hold a row and drag it.
- **The film of the hour.** The ring's and the thread's colours are graded a little by the light outside: portrait film while the sun is low, slide film in clear daylight, a soft one under cloud, tungsten at night. *Say:* `which film`. *Switch:* Settings › Look › Colour.
- **Minute repeater.** The time struck: low for the hours, high and low for the quarters, high for the minutes; on vibrate or silent hours and quarters are felt. *Way in:* tap the ring with two fingers, or search `strike the time`; again: stop. Also for a gesture or a rule.
- **Colours of today's photos.** From 17:00 the main colours of the photos you took today, moved to the nearest of the palette, tint the ring and the thread. Read on the phone. *Switch:* Settings › Look › Colour.
- **Taste, tried out.** One thing of the look at a time in two variants (space, strength, the thread's light), the day's drawn by lot; the one you find things faster with stays, once ten days of each show a clear difference. *Say:* `taste`, `forget my taste`. *Switch:* Settings › Look › Colour.
- **Night mode.** *Way in:* Settings › Look › Display.
- **Haptics and sounds, ringtones.** *Way in:* Settings › Look › Haptics & sounds.
- **Reduce motion.** *Way in:* Settings › Home › Motion (off by default).
- **Watch face, icon pack, Gboard theme.** In the repository: `watch`, `icons`, `extras/gboard`.

## Backup, updates and faults

- **Updates.** Checked every six hours, installed after a tap. *Way in:* Settings › Backup & about › Updates.
- **Backup to a file.** *Way in:* Settings › Backup & about › Backup.
- **Snapshot in the vault.** *Way in:* Ask `snapshot export`, `snapshot restore`.
- **Faults.** *Way in:* Ask `doctor` or `self test`; a file to report one: Settings › Backup & about › Diagnostics. It also says which part held a screen up for over 80 ms, and how often.
- **Search the settings.** A field at the top, and a filter for what you changed. *Way in:* search `settings`.
- **Forget what was learnt.** *Way in:* Settings › Ask & learning › Learning.

## Pages and actions

Each of these opens or runs in the same ways: its name in the search bar, Ask (`open peak finder`), the list *TN-HUD apps*, a gesture or an NFC tag (Settings › Home › Gestures), a rule (`when I plug in, wind down`; actions only), and `tnhud run ID` from Termux.

### Pages

| Name | What it is | ID |
|---|---|---|
| Insights | privacy audit, breach check, battery & thermal, places, room sense, habits, report card | `insights` |
| Paths | Dark OSM map & topo heatmap, walks/runs/rides, side quests, summits, isochrones, max square, signal map | `paths` |
| Peak finder | name the hills you look at | `peak` |
| TN-HUD settings | look, tiles, lock screen, permissions | `settings` |
| Watch accuracy | time your wrist watch against network time, s/day | `watch` |
| Shopping list | what to get, groceries or anything else (household, pharmacy, tech, clothes, gifts); from your messages, and at the right shop | `shop` |
| Side quests | a place near you you've never been, every Saturday; your unlocked map | `quests` |
| Trip & packing | your next trip from the calendar: brief, weather, holidays, packing list | `trip` |
| Weekend plan | a walk in the dry hours, dinner, someone to ask; from the forecast and your free time | `weekend` |
| Week ahead | each day's events and weather, bins, bills, birthdays, trips; join buttons for online meetings | `weekahead` |
| Postcard | a photo from your trip and a few lines, sent to someone | `postcard` |
| Photo Assist | film recipe for the light now, your recipes, DOF, ND, sunpath, NPF, timelapse, golden hour, peak finder, summits, stars, firmware | `fuji` |
| Light meter | the phone's light sensor as an incident meter: shutter for your aperture, ISO and ND filter | `meter` |
| Stars tonight | the dark, moonless, clear hours tonight, the Milky Way's core, exposure for the X-T50 | `stars` |
| Buzz me home | walk home with the phone in your pocket: two short buzzes left, one long right | `buzzhome` |
| Buzz me to work | walk to work with the phone in your pocket: two short buzzes left, one long right | `buzzwork` |
| Summits | the peaks your walks reached, and the near misses | `summits` |
| Sun & moon lines | where the Sun and Moon rise and set, and when they line up behind a peak or place | `align` |
| Kitchen | recipes, groceries, dinner countdown, ferments, errands, in-season produce | `kitchen` |
| Ferments | sourdough, kimchi, cold-proof dough, kombucha: checks and a log | `ferments` |
| Music terrain | your library as land: tempo east, key south, hills where you play most; draw a path and it becomes a playlist | `terrain` |
| Music library | covers, artist spellings, feat., duplicates and gaps in your music files | `musiclib` |
| Rewind | what you play: hours, top artists, albums and tracks, and albums to rediscover | `rewind` |
| Game night | the board games of yours that fit the people and the time | `gamenight` |
| Backlog roulette | a game from your Steam library for tonight's free time | `roulette` |
| Isochrones | how far you get in 15, 30 and 45 minutes on foot and by tram, bus and train | `iso` |
| Room sense | which room you're in, from the Wi-Fi; what each room does | `rooms` |
| The week as a weave | a thread for each day through the hours: together where two days were at the same place | `weave` |
| Growth rings | the last year as a trunk: a ring for each day, wide when much was going on | `rings` |
| The river of places | how your time at each place widened and narrowed over thirteen weeks | `river` |
| The delta of your walks | a year of paths as one river system: the more often you went a way, the wider it is | `delta` |
| The orbit of your sleep | each night a point by bedtime and wake-up, joined to a curve | `orbit` |
| Focus figures | the figure two pendulums draw for each focus session | `figures` |
| The true sun | how far the sun is from the clock today, and the figure of eight it draws over a year | `sundial` |
| What it has learnt | each thing the launcher learns from you, how far it is, its switch, and what might go | `learnt` |
| Is this normal | steps, charge, screen time and spending now, beside your own days at this hour | `normal` |
| When it changed | the day a habit shifted, and what else shifted that week | `changes` |
| Develop the day | photos, people and places of a day as a print that comes up, to keep in the vault | `develop` |
| Service intervals | what you do every so often, by the time you usually leave between | `service` |
| Told as stories | the last day's messages by what they are about | `stories` |
| Make me an hour | time on a full day, the least trouble first | `hour` |
| The week, solved | open tasks over the free time of seven days, what gives way, into the calendar | `solve` |
| Month's end | where this month's spending is likely to land | `month` |
| The month as a score | sleep, steps, focus, meetings and screen day by day, with a bracket where two move together | `score` |
| Contact sheet | the photos of a day in frames with their numbers; tap a number to mark one in red | `contact` |
| Phases of the day | what your days are made of, how long each part lasts and what follows | `phases` |
| Signal map | mobile signal where you've been; the best spot for a call | `signal` |
| Max square | the largest square of explored cells, and the cells that make it bigger | `square` |
| Errands | the quickest walk to every errand while it's open | `errands` |
| Groceries | the shopping list in the shop's order, the pantry, what to cook from it | `groceries` |
| Chronicle | day replay with Dark OSM map, daily brief, week ahead, weekend plan, year in pixels, trip brief, Obsidian export | `chronicle` |
| Year in pixels | the last twelve months a square a day | `year` |
| Model report card | how well TN-HUD's guesses held: hit rate, calibration, habits that moved | `card` |
| Area scan | what is around you, from Wikipedia (sends your position, rounded) | `scan` |
| Ask | GHOST AI: live web search, OSM nearby open places, Obsidian RAG, macros, voice, brain dump & phone daemons | `ask` |
| Phone | keypad, recent calls, contacts | `dialler` |
| Routines | Privacy Sensor Matrix (CAM/MIC/LOC), place profiles, per-app rules, triggers and automatic modes | `routines` |
| Add plug-in | something another app does for a rule, such as a habit ticked in Loop Habit Tracker | `add plug-in` |
| Days like this | the three days most like today, and how they went | `days like this` |
| What pulled me in | long scrolls traced back to what started them | `what pulled me in` |
| What should I hold | holding pop-ups until an hour, tried on your last days | `what should I hold` |
| Moment of the last photo | the home at the hour your last photo was taken | `moment` |
| Notification history | searchable 7-day log of past notifications | `notehistory` |
| Unified inbox | WhatsApp, Telegram, Gmail, Signal and calls in one stream with inline reply | `inbox` |
| Dossier | what you know about a person: last talked, notes, birthday, shared plans; opens on the last one shown, or search a name, number, email or company | `dossier` |
| Photo frame | put a photo's EXIF (camera, lens, settings) in a frame under it, to share | `exifframe` |
| TN-HUD apps | every hub, mode and tool in one list | `apps` |
| Daily brief | today's timeline, 0m gaps, weather, Obsidian tasks, VIP comms and daily export | `brief` |
| Battery & thermal | live wattage, voltage, temperature, drain rates and 80% charge guard | `battery` |

### Actions

| Name | What it is | ID |
|---|---|---|
| Voice to Obsidian daily | speak a note directly into today's Obsidian daily file | `voicedaily` |
| Scratchpad | floating pure-black note overlay over any app, sends to Obsidian or Claude | `scratchpad` |
| Power & system | lock, screen off, 60/120 Hz, travel mode, trim caches, restart SystemUI, reboot | `power` |
| HUD modes | switch atomic DEEP WORK, COMMUTE, HOME EVENING, PHOTO WALK, TRAVEL or NIGHTSTAND | `mode` |
| Vault config snapshot | export or restore TN-HUD settings, recipes, snippets and rules to Obsidian | `snapshot` |
| Social kill switch | strip location, clipboard, mic/cam, scans and background from all social apps via Shizuku | `privacy_kill` |
| Block social cam/mic/loc | block camera, audio and location for Instagram, Facebook, Bluesky, Cosmos, Mastodon, Reddit and Threads via Shizuku | `privacy_sensors` |
| Restore social apps | restore default Android permissions for social media apps via Shizuku | `privacy_restore` |
| Ad Shield on | enable Private DNS ad blocking, disable Android Ad-ID, Privacy Sandbox and Samsung telemetry | `adshield_on` |
| Ad Shield off | restore automatic Private DNS and Ad-ID settings | `adshield_off` |
| QR & Ticket Wallet | max-brightness #000000 QR sheet for Wi-Fi, DB rail tickets, and boarding passes | `qrwallet` |
| Haptic Pacer | screen-off cadence metronome (SPM) and HIIT interval vibration pacer | `pacer` |
| Morning radio | your briefing read aloud now | `radio` |
| Wind down | a minute of slow breathing, then night mode until the morning | `winddown` |
| Ask by voice | on-device speech recognition; nothing is sent | `listen` |
| Brain dump | say it all; it's sorted into shopping, to-dos, events, people, bills and notes | `dump` |
| Words from your day | flash cards from your notifications in the language you learn | `vocab` |
| Spar | a role-play in the language you learn, each reply corrected | `spar` |
| Show the map | the map behind the home | `map` |
| Sys sheet | battery, memory, storage, network, the log | `sys` |
| Home: NOW view | the day as a whole | `view_now` |
| Home: WORLD view | the weather, the sky, the way around | `view_world` |
| Home: FOCUS view | what there is to do | `view_focus` |
| Home: OPS view | the phone, its security and who waits | `view_ops` |
| Scene: Bedside | Do Not Disturb until the alarm, night mode; again: off | `scene_bed` |
| Scene: Front door | what you usually carry that isn't with you, when to leave, open to-dos | `scene_door` |
| Scene: Desk | focus for 90 minutes and the FOCUS view; again: off | `scene_desk` |
| Access audit | apps that can read your screen or notifications, act as device admin or draw over apps | `access` |
| Pick a region | a piece of the screen: copy its text, translate, ask, take a colour, drag the picture out | `region` |
| Replay: yesterday | where you were and what you used yesterday, in stretches (the replay, 14 days; ask "what was I doing tuesday around 3" for a moment) | `yesterday` |
| Departures as a note | the next trains, trams and buses from the nearest stop as a notification; for a rule | `trains` |
| Strike the time | as a minute repeater: low for the hours, high and low for the quarters, high for the minutes; again: stop | `repeater` |
| What if I leave… | which of today's events you would make or miss if you left in 20 minutes (ask "what if I leave at 8:40" for a time) | `leaveat` |
| Fork the day | day B: drag today's events on the dial and compare free time, clashes, rain and the way with the day as it is; keep it or drop it | `fork` |
| What moves with what | links across 60 days of your sleep, steps, screen time, daylight, focus, music, meetings and the weather; only those that hold up | `ties` |
| The trial | an experiment on yourself with days dealt at random (ask "does no phone after 22:00 help me sleep"); how it is going | `trial` |
| Work back from the next event | what has to happen before it and by when: wake up, eat, get ready, plug in, leave (ask "work back from the dentist"; on the dial, pull an event inward) | `workback` |
| Send clipboard to PC | the clipboard as a line in the vault's phone/ToPC.md, synced by git (ask "send <text> to my pc" or "note to pc: ...") | `topc` |
| Whisper mode | Ask answers with three faint taps and the first line instead of speaking; on by itself on vibrate or silent | `whisper` |
| Focus 25 minutes | Do Not Disturb with the feeds hidden for 25 minutes; again: stop | `focus` |
| Breached password check | is a password in a known breach? Only five characters of its hash leave the phone | `pwned` |

## Typed commands

Short commands typed to Ask, answered at once without the model. Two can be joined with a bar: `slots | wa alex`, `food oats | copy`.

| Command | What it does |
|---|---|
| `next`, `free`, `slots tomorrow`, `leave` | The next events, today's gaps, free hours copied as text, when to leave |
| `cal + title 14:30 45m`, `cal word` | Adds an event; finds one |
| `timer 10 pasta`, `alarm 7:15` | Samsung Clock |
| `focus 25`, `focus 25+5`, `focus off` | A focus session, with breaks |
| `mode`, `mode deep work`, `mode off` | HUD modes |
| `awake 30m`, `sleep 20m` | Keeps the screen on; fades the music out |
| `daily text`, `obs`, `obs read note`, `pad`, `paper id` | Obsidian: today's note, open, read, scratchpad, a paper |
| `wa name`, `tg name`, `mail name`, `who name` | Opens the chat, a mail, what waits from someone |
| `claude text`, `gem text`, `drive word` | Hands over to Claude, Gemini, Google Drive |
| `lastlink`, `lastaddr`, `dl`, `dl open` | The newest link or address from notifications; recent downloads |
| `clip`, `clip clear`, `snips`, `snip key text`, `unsnip key` | Clipboard history; keyboard snippets |
| `dns off`, `dns auto`, `dns adguard`, `dns quad9`, `dns cloudflare` | Private DNS |
| `cell`, `netinfo`, `trim`, `doctor`, `power`, `travel` | Battery, network exit, caches, checks, power sheet, travel mode |
| `db`, `db mannheim` | Trains from a station |
| `dof 23 8`, `nd 1/125 10`, `npf 16 1.4`, `tl 24 15 4`, `sunpath`, `light` | Camera sums and the light now |
| `recipe`, `cook word` | A film recipe; a kitchen recipe |
| `food oats`, `syn word`, `etym word`, `wiki topic` | Food facts, synonyms, origin of a word, Wikipedia |
| `tz`, `tz add oslo`, `tz rm oslo` | World clocks |
| `macros`, `macro name`, `mix mood` | Macros; a mix from your music |
| `inbox`, `photo`, `brief`, `bat`, `routines`, `history` | Opens that page |
| `float app` | The app in a floating window |
| `help` | The ring's gestures as a drawing |

## All switches

Every switch and choice in the settings with its default, group by group, in the order of the settings. Buttons, permissions and lists are not repeated here. The field at the top of the settings finds any of them by name.

### Home

| Card | Switch | Default | What it does |
|---|---|---|---|
| Home | Views follow the situation | on | The home and the lock choose the view from what you do, where you are and what is planned, rows you open here come up, the words under the home you have not chosen become the apps you use here, and the forecast learns from the apps you open and the places you are at (90 days, kept on the phone). |
| Home | The guessed day | on | The thread goes on with what your days suggest, the ring glows where you usually leave, and a few words say when today is different. |
| Home | The day fits the moment | on | Fewer, larger lines on foot, only what is left when winding down, one answer for a glance. |
| Home | The last hour, large | on | Within an hour of an event or of leaving, the ring shows that hour instead of the day. |
| Home | What follows an event | on | For twenty minutes after an event its row turns into what usually comes next. |
| Home | Seen rows shrink | on | A row looked at a few times without doing anything about it shrinks to its name until it changes. |
| Home | Room goes to what matters | on | On now rows get room by how much they matter; the rest is named at the foot. |
| Home | Found in three taps | on | In the empty search bar, words that split everything on the phone. |
| Home | Sliders with a memory | on | Brightness and volumes have a soft notch where you usually stop. |
| Home | Early warning | on | In the morning, the plan that most likely goes wrong and the small change that helps most. |
| Home | Gestures sized to you | on | How long a hold rests and how far a swipe goes follow your own taps and swipes. |
| Home | Free time that is free | on | A line inside the ring marks the free time ahead you can really use. |
| Home | A figure under the rows | on | One figure when it has something to say: departures, rain, charge, sleep, pace, the evening, what slips, plans that wait for each other, people gone quiet, today against the usual, what today went to, the week. |
| Home | One question a day | on | In the morning about today or in the evening about tomorrow, a row asks the one thing that would settle most of what is open. |
| Home | A pause in a loop | on | After five short visits in a row to the same feeds, chats or games the next one takes a second longer and says what usually ended such rounds. |
| Home | What matters leads | on | The home's figures put first what needs you now: what the phone is doing, alerts, then by the moment's own rules (the next event close, rain coming, chats waiting, a low cell) and by how often you open each row. |
| Home | Moments on the timeline | on | Just below NOW when they matter: a film recipe in good light, the week's photo assignment, golden hour, peaks in view, the skyline. A tap opens its page. |
| Home | Odds | on | Each event you have to get to shows how likely you are to be there in time: the rest of the day played a thousand times, with your trips' own spread. A row warns under 85 %. |
| Home | How long things take | on | Events that come again are timed; the usual length is said, shown on the ring and used for free time, ways and odds. |
| Home | Terminal below the ring | off | All of a view’s figures as rows, in place of the thread with the day. A tap on the bright view’s name does the same. |
| Home | Density | Standard | How much the timeline packs in: compact closes it up, roomy spreads it out. |
| Header & map | Terrain behind the home | on | The topographic map of where you are, faint behind start's home (fainter as you scroll), with its clouds, rain, fog and light moving. |
| Header & map | Map style | Auto | Auto: the street map (the default): roads and named trails from OpenStreetMap, the lat/lon graticule when there are none to draw. Street: the same, always. Transit: rail, tram and subway lines with their stops. |
| Now | Situation first | on | While something is happening (the next turn, a running timer, your walk or run, driving, a meeting), it is the situation the moments go by: quiet hours wait, and its moment opens what is going on. |
| Now | Learn what you open | on | TN-HUD counts which apps and moments you open at which time, place and with which devices, to rank the moments and fill the app list’s “for now” row. Kept on the phone. |
| Now | Morning briefing | on | After the first unlock of the day, when it is before noon, for 90 minutes or until tapped: the day's temperature range, the first event, when to leave and the messages that came in overnight. |
| Now | Evening shutdown | on | At home from 20:30 until tapped: tomorrow's first event, the to-dos still open, whether an alarm is set and the battery. |
| Motion | Reduce motion | off | No sliding rows, pages or tilt; now's changes fade instead of moving. Also on whenever Android's animations are removed (Accessibility). |
| Motion | Motion | on | Everything comes out of the day's thread and goes back to it: the thread runs down as a page opens, what hangs on it slides out and settles, a tap plucks it, a line runs under an app as it opens. |
| Motion | Morning boot | on | The first unlock of the day opens start behind a second and a half of boot lines with the day's numbers: sleep, alarm, battery, weather, messages, the first event. A tap skips it; never with reduce motion. |

### Lock screen

| Card | Switch | Default | What it does |
|---|---|---|---|
| Lock screen | Ridgeline map | on | The terrain around you as stacked elevation profiles in the lower third, like a horizon, with a dot on your row, so the clock stays on plain black. Elevation tiles from the AWS open data set (fetched once per area). |
| Lock screen | The day's signature | on | A faint flow field behind the lock screen, new every day and growing through it: the steps so far set its strands, the day's events how wild it turns, the wind its drift, the temperature its warmth. |
| Layout | Lyrics | on | Under the playing track: the line being sung, typing itself out, and the next one, from LRCLIB (the track's title, artist, album and length are sent once per track). |
| Layout | What to wear | on | Mornings, the weather beside the clock says what to wear for the rest of your day (the coldest it gets with the wind, rain and from when). |
| Layout | Hike summary | on | After a hike (3 km or 100 m climbed today) the status line shows the day's distance, climb and time. |
| Layout | Keep the lock screen on | 30 s | One UI turns an untouched lock screen off after about 10 s, whatever the screen timeout is. With the TN-HUD pull-down service on, TN-HUD keeps it on this long after it wakes, and again after each touch. |
| Layout | Names on the lock | off | Off: the chats row on the lock screen says only which apps have messages waiting and how many, not who wrote or what. The home itself still shows them after the unlock. |
| Layout | Raise to peek | on | Picking the phone up types the newest notification into the first row again for five seconds. |
| Layout | Privacy mask on lock | off | Keeps the home-like lock dial, corner chips and side boxes while masking event titles and messages until unlocked. |
| Layout | Compact lock notifications | on | Shows notification counts on the lock screen instead of full message previews. |
| Layout | Touch the lock screen | on | Needs the TN-HUD pull-down service (Permissions): a transparent layer over the lock screen takes taps, swipes and holds on the dial, the rows and the music keys; the rest of the lock screen works as before. |
| Layout | Lead with the likely reason | on | The lock puts first what you most likely picked the phone up for, learnt from the first app you open after unlocking. |
| Layout | Situational lock | on | The lock screen becomes what the phone is doing: navigating (the next turn, full screen), driving (a car's Bluetooth: the track and the next event, no message text), listening on headphones (three huge bands for previous, play / pause and next, drag for volume), a meeting on now (its time left), late at home (a quiet clock and the one message that matters), and a dim, muted slate at night elsewhere. |
| Layout | Failed unlocks | off | Counts failed PIN, pattern or password attempts (not fingerprint or face misses) and shows them on the lock screen, then once on start after you unlock. |

### Look

| Card | Switch | Default | What it does |
|---|---|---|---|
| Colour | Accent from the music | on | While something plays, the accent takes the album art's colour (lifted to read on black). |
| Colour | Accent follows the situation | on | Violet in quiet hours at home, amber while saving battery, red on a low battery, teal while you are in another time zone than home's. |
| Colour | Colour layers | on | Colour carries a second reading on what never moves: the clocks' outline is the sun's height (blue night, purple twilight, orange golden hour, cyan day), the date is today's calendar (green free, orange heavy), the lock screen's day name and the clock tile's temperature are the temperature, and the status bar's battery turns yellow when it won't last until your bedtime. |
| Colour | Colours of your own day | on | The ring and the thread take their colours from where you usually are at each hour; trips, days off and weeks at home shift them a little. |
| Colour | Calm on a full day | on | The fuller the rest of the day, the less colour; only the next thing keeps its own. |
| Colour | Strength by the light | on | Stronger in the sun, softer in the dark; the light sensor runs only while the home is in front. |
| Colour | The past as fine strokes | on | What is over of the ring, dense where much was going on. |
| Colour | Apps told apart | on | Two apps with notifications at the same time never have the same colour. |
| Colour | Music behind the lock | on | While music plays, a standing wave's figure is the faint field behind the lock. |
| Colour | Colours of today's photos | on | From 17:00 the main colours of today's photos tint the ring and the thread. |
| Colour | The charge as a coat | on | While charging, a pattern grows behind the lock as far as the battery is full. |
| Colour | The film of the hour | on | The ring's and the thread's colours are graded a little by the light outside. |
| Colour | Double exposure | on | Behind the lock today's way over that of the same weekday a week ago. |
| Colour | The moon by the date | on | The lit edge of the moon beside the lock's date. |
| Colour | Taste, tried out | on | One thing of the look at a time in two variants; the one you find things faster with stays. |
| Colour | Sky tint | on | The accent follows the real sky: pink at dawn, teal in the morning, cyan at midday, amber in the golden hour, blue at dusk, violet at night, and grey under a thick overcast. |
| Colour | Day / night cycle | on | The accent follows the sun: cyan by day with a softer glow, your accent's brighter night colour after dark (cyan turns magenta), blended through dusk and dawn. |
| Behaviour | Adaptive density | on | The home rows tighten to 85 % when the phone lies flat or on its side, so more fit; held upright they keep their size. |
| Behaviour | Shake to confirm | on | While Ask is waiting for a tap on Do it, three hard shakes do it. |
| Behaviour | Whisper mode | off | Ask does not speak: three faint taps and the first line on screen. Also on by itself when the phone is on vibrate or silent and no headphones are connected. |
| Behaviour | Voice from anywhere | on | Hold both volume keys for a moment: Ask listens, also over the lock screen. |
| Behaviour | Usual app | on | One row: the app you open at this hour, on three days or more of the last 14 (read on the phone, from launches only). |
| Behaviour | Prepared answers | on | Between 04:00 and 07:30, once a day (over 40 % battery or charging), the phone's own model answers the questions you usually ask in the morning, so they are ready when you ask. Nothing leaves the phone. |
| Behaviour | Morning card | on | Once a day, 05:00 to 11:00: one row with today (events, when to leave, what to wear, the first free hour) for 15 minutes. |
| Behaviour | Event threads | on | One row joins an event with the messages and tasks that share its words; 15 minutes before it starts it becomes a brief. |
| Behaviour | Unusual days | on | A row on the home when steps or screen time run far from your usual (after 14:00, from five days of history). |
| Behaviour | Clipboard chip | on | What you just copied (a tracking number, link, address, date or phone number) gets one row with the action, for 30 seconds. Codes and passwords never do. |
| Behaviour | One accent | on | Rows on the home and lock screen use the accent colour; only red (needs you) and orange (changing) keep their own. Off: every row keeps its own hue. |
| Behaviour | Clock size | Small | The clocks on the home screen, lock screen, pull-down and wallpaper. Small leaves the time to your watch; the screen saver keeps its large clock. |
| Behaviour | Accent | Cyan | The colour for the glow, the view bar, meters, the sys sheet's edge and the lock screen's highlights. Red glows hardest, amber softest. |
| Display | Night mode | Off | A dim, muted slate in place of colour after dark: easy on the eyes. Applies to the lock screen and the screen saver. |
| Haptics & sounds | Haptics | on | A light tick when you press a tile or row, a firmer one on a pull to refresh. |
| Haptics & sounds | Sounds | off | Short sounds of glass, wood and air, all in the ringtones' key; pick one per event below, or turn single ones off. Quiet in silent and vibrate mode. |
| Haptics & sounds | Motion sounds | on | With Sounds on: sounds made for the home's animations and keys, each as long as what it goes with. A finger landing on the home or the lock is barely there, and unlocking steps up two tones. |

### Apps & panel

| Card | Switch | Default | What it does |
|---|---|---|---|
| Switcher | Switcher pairs | on | Two open apps you hop between six times a day become one more row that opens them side by side. |
| Status bar | HUD status bar | on | TN-HUD's own status bar over One UI's, in the home's plain words: how many notifications, what the moment is about, call / DND / ringer / VPN, the network and the battery. Takes no touches; hides while an app is fullscreen. |
| Status bar | Status bar: live slot | on | Between the count and the flags: a running timer, the next turn, the next bus at your stop, your walk, an event within 30 minutes, or your headphones’ battery. |
| Panel everywhere | Status bar tap | on | Tap the status bar in any app to open the HUD panel; swiping down still opens One UI's shade. Needs “TN-HUD pull-down” switched on in accessibility settings. |
| Panel everywhere | Panel size | Wide | One panel, sliding in from the left: the clock and battery, SYS (the readouts, folded to a line until you open it), quick actions and your notifications, on the home and over any app. |
| Panel everywhere | Tap area | Left half | Part of the status bar that opens the HUD panel. |
| Panel everywhere | Show the tap area | off | Tints it cyan, to check where it sits. |
| Panel everywhere | Thread over apps | on | A hair of the thread at the right edge of every app. Tap or pull it: what fits the screen (a time, an address, a code, an answer) and your last apps; slide along and let go to pick. |
| Keyboard | Key height | Medium | Taller keys are easier to hit; the keyboard is capped at half the screen. |
| Keyboard | Autocorrect | off | A finished word that no word list knows becomes the nearest word, when there is one a slip of a key away; backspace right after puts it back and the word is left alone from then on. English, German and Polish lists. Off by default. |
| Keyboard | Keys that fit your thumbs | on | The keyboard learns where you really hit each letter; only an average per letter is kept. |
| Keyboard | Smart punctuation | on | A second space types a full stop and a space; the space a suggestion leaves comes off before a comma, full stop or question mark; "dont" becomes "don't" and "i" becomes "I" (English); in German "koennen" becomes "können" when the plain spelling is no word. |
| Keyboard | Typographic quotes and dots | off | Straight double quotes become the language's own (“English”, „German“) and three full stops become …. Off by default: code and commands want the plain ones. |
| Keyboard | Answers from the phone | on | When the last message in a chat asks something (when, where, are you free), the strip offers what the phone knows: calendar, contacts, plans, places, saved notes. Tap to insert, or DRAFT for a reply written on the phone. |
| Keyboard | Names from contacts | on | Once a day the keyboard reads the first names and surnames in your contacts (nothing else), so it offers "Anna" with its capital and never "corrects" a name. Stays on the phone. |
| Keyboard | Next words from the model | off | After you stop typing for a moment, a blue chip offers the next words from Ask's model on the phone. |
| Keyboard | Number row | off | A row of digits above the letters. Off by default: the top row of letters gives its digit on a long press (the small figure in the corner), and ?123 has them all. |
| Keyboard | Key-press preview bubble | on | Chamfered pop-up letter above tapped keys (never shown in password fields). |
| Keyboard | Two spaces make a full stop | on | A second space after a word becomes ". " and the next letter is capital. |

### Notifications

| Card | Switch | Default | What it does |
|---|---|---|---|
| Cards & pop-ups | Questions still open | on | A question someone asked you in a chat of two that is still open after a day comes back on the thread once, with reply. TN-HUD sees your answer when you send it from TN-HUD or write it with its keyboard, else tap answered. |
| Cards & pop-ups | Waiting for an answer | on | A question you asked in a chat of two that has no answer after two days comes back once. For what you write with the keyboard, the name at the top of the chat is read off the screen when you begin. |
| Cards & pop-ups | Messages begun | on | A message begun with TN-HUD's keyboard and not sent stands on the thread after ten minutes, until the next day. |
| Cards & pop-ups | ntfy messages | on | What a script or your PC sends to a topic you follow in the ntfy app stands on the thread and can start a rule. Does nothing without the ntfy app. |
| Cards & pop-ups | A look back on Sunday | on | On Sunday from 18:00 one row: what started most of your long scrolls that week, or an app whose pop-ups could have waited, with "hold until". |
| Cards & pop-ups | Notifications learn from you | on | The panel lists the apps whose notifications you open first; apps you nearly always swipe away stop popping up. |
| Cards & pop-ups | Conversations across apps | on | In the panel, one person writing in two apps (WhatsApp and SMS, say) shows as one thread. |
| Cards & pop-ups | Notification cards | on | New notifications drop in at the top of start as cards: tap opens, swipe up collects, swipe sideways clears. |
| Cards & pop-ups | Cards replace pop-ups | on | While Android's own pop-ups are off (adb: settings put global heads_up_notifications_enabled 0), the TN-HUD pull-down service shows each notification that would have popped up as a card over any app, with quick replies on messages. |
| Cards & pop-ups | Cards over fullscreen apps | on | As Android's own pop-ups. Off: games and videos that hide the status bar aren't interrupted, but for calls and alarms. |
| Cards & pop-ups | Notification feed | on | Notifications in the panel: swipe right to open, left to dismiss. |
| Cards & pop-ups | Gig lines | on | With the fixer feed and the on-device model on, each card gets a one-line gig in the feed's netrunner voice (“courier run, package inbound, 14:00 drop”), its facts kept. Secret and lock-hidden notifications are never read. |
| Busy & quiet | An allowance for each app | on | Pop-ups come in full, as a line or as a mark by how you treat that app's. |
| Busy & quiet | Hold pop-ups while busy | on | In a meeting or focus, walking, cycling, driving or with the phone face down, pop-ups that aren't messages, calls or important wait and come as one card at the next break. |
| Busy & quiet | Pop-ups at a pause | on | In the middle of something in an app, pop-ups that aren't urgent wait until you go to another app or home, unlock, get up, or ten minutes have passed. |
| Busy & quiet | Face-down ledger | on | After a flip of 90 seconds or more, a dock row for half an hour says what came in while the phone was face down, and five minutes or more counts as focus time. Needs the notification history (Feel and history). |
| Busy & quiet | Focus turns the screen grey | off | While a focus session runs, everything is shown without colour. Focus, timed silence, quiet places and face down are modes of their own in Android's settings, so one ending leaves a Do Not Disturb you set alone. |
| Busy & quiet | Flip to quiet | on | Face down on a table and still for 3 seconds: a short tick, and the ringer goes to vibrate (or Do Not Disturb comes on) until you pick it up. A ringer already quiet, or a Do Not Disturb you set, is left alone. |
| Busy & quiet | When flipped | Vibrate | Vibrate works on its own; Do Not Disturb needs its access, or Shizuku. |
| Busy & quiet | Quiet at venues | on | Staying at a cinema, theatre, concert hall, arts centre, place of worship or library switches the ringer to vibrate; leaving puts it back. OpenStreetMap is asked once per spot (its position only). |
| Busy & quiet | Quiet routines | off | Where and when you usually silence the phone (three times at the same place and hour), TN-HUD sets vibrate on arrival and sound again when you leave. |
| Busy & quiet | Scrolling nudges | on | A card after 30 minutes in one app, or a burst of app switching (from Android's usage events). |
| Alerts | Quiet hours | on |  |
| Alerts | Quiet from | 23:00 |  |
| Alerts | Quiet until | 07:00 |  |
| Feel and history | A vibration for each kind of app | on | On a TN-HUD pop-up card: a chat, mail, the calendar, money, a delivery and a social app each have their own, so the phone in a pocket says which it was. |
| Feel and history | A short tone with it | off | Only with the ringer on. |
| Feel and history | Keep a week of notifications | on | On the phone only, to search with Ask ("search notifications for dentist"). Not kept: secret ones, sign-in codes and the phone's own status. "forget notification history" empties it. |
| Feel and history | Keep two months | off | Notifications, the day replay and the places you were at are kept for 60 days instead of 7 and 14, so questions about your days reach further back. On the phone only. |
| Feel and history | Stealth night accents | on | Softly attenuates neon accent brightness ~30% in NIGHTSTAND mode or after midnight while keeping pure #000000 black. |

### Ask & learning

| Card | Switch | Default | What it does |
|---|---|---|---|
| On-device model | Ask on this phone | off | Needs Download & set up once (below). |
| On-device model | Keep loaded | While in use | How long the model stays in memory (about 2.6 GB while loaded; loading takes about 10 seconds). In use (while the phone is) loads it when the screen comes on and lets it go once the screen has been off for 5 minutes. |
| On-device model | Learning | German | The language for explain and the vocab cards. |
| On-device model | Voice | Phone's | Speech recognition on the phone only (Android 12+); the language's model is downloaded by Android if missing. |
| On-device model | Ask: questions for now | on | On Ask's first page, the questions you usually ask around this hour and on this kind of day (asked at least twice, lately), one tap to ask. A cross hides one for good. |
| On-device model | Ask's persona | on | GHOST: Ask answers as a dry, quick netrunner construct riding along in your phone, a little street slang at most, plain whenever it's serious (health, money, safety). Off: a plain, concise assistant. |
| On-device model | Speak the answers | on | When you asked by voice, the answer is read out, a little slower than usual. |
| On-device model | Plans in messages | on | A message that proposes a time (“dinner Friday 7?”) gets a chip in the pull-down that opens your calendar's new event, filled in. Nothing is added until you save it there. |
| On-device model | Messages in English | on | A message in another language gets an English line under it in the pull-down. |
| On-device model | Only urgent while you focus | on | During focus or Do Not Disturb, message pop-ups wait while the model reads them; only urgent ones (“call me asap”, “I'm outside”) come through, with three long buzzes. The rest come at the next break. |
| On-device model | Keep your promises | on | A reply you send from TN-HUD that promises something (“I'll send it tomorrow”) is kept with that person and shown when they next get in touch. |

### Days & notes

| Card | Switch | Default | What it does |
|---|---|---|---|
| Days & plans | Side quests | on | Every Saturday a named place within 1.5 km you've never been to (a café, park, viewpoint, museum, artwork, bookshop…) becomes your quest; get within 60 m and it's unlocked on your map (search “side quests”). |
| Days & plans | Trips and packing | on | Your next trip in the calendar (multi-day events, flights, trains, hotels, “to Oslo”) gets a packing list from the nights, the forecast there, the plug and your past trips, and a brief from Wikivoyage told by the on-device model (search “trip”). |
| Days & plans | Flight mode by itself | on | On at take-off, off after landing, from the barometer: a plane's cabin climbs to about 2,000 m of pressure within minutes, and comes back down on landing. |
| Days & plans | Out of the window | on | During a flight, a quiet notification names the town below and the cities, peaks and lakes to the left and right. |
| Days & plans | Jet-lag plan | on | Before a trip 3 hours or more away in time, bed and the alarm move an hour a day towards it (up to 3 days; going east the smart alarm rings earlier). |
| Days & plans | Weekend plan | on | Friday afternoon, a plan for Saturday and Sunday: a walk in the driest free hours, dinner somewhere open, and someone you haven't seen in a while to ask, with ADD, SWAP, GO and INVITE (search “weekend”). |
| Days & plans | Week ahead | on | Sunday from 17:00: the coming week's days, events (JOIN for Teams, Zoom and Meet links), weather, bins, bills, birthdays and trips, with one line on it (search “week ahead”). |
| Days & plans | Smart alarm | on | When the morning needs more time (snow or ice, heavy rain, an early first event, or an RNV or DB disruption before you leave), TN-HUD rings up to 45 minutes before your alarm, which stays as it is (Clock, Sleep Cycle…). |
| Everyday | Overdue nudge | on | Once an evening, one notification when people in your dossier groups are past their usual rhythm of calls and messages (each person at most once a week). |
| Everyday | Gift ideas | on | When someone writes that they want, need or would love something (“I really need new running shoes”), it goes on a gift list in their dossier; a week before their birthday you get the list. Tap an idea in the dossier to remove it. |
| Everyday | Shopping list | on | When someone asks you to buy or pick something up (“can you get milk?”, “we need batteries”) or says it has run out, it goes on the shopping list (search “shopping list”): groceries, household, health, tech, clothes or gifts, each in its own section. |
| Everyday | Shops closed tomorrow | on | On a Saturday or the day before a public holiday (your state's too), between 14:00 and 19:00, a nudge when the shopping list has something on it. |
| Everyday | Bills and due dates | on | A notification that looks like a bill (“Rechnung”, “due”, “Lastschrift”…) is read for payee, amount and due date. Two days before, a reminder; within a week, a countdown on the home clock tile. |
| Everyday | Spending so far | on | Payment notifications (Google Wallet, PayPal, your bank's card alerts) are read for amount and shop: today and this week on the home clock tile, the week by shop in Ask. The same payment told twice counts once. |
| Everyday | Return deadlines | on | A notification that an order was delivered starts the return window (as stated, else Amazon 30 days, Zalando 100, otherwise 14); three days before it closes, a reminder. |
| Notes & screen time | Phone notes in Obsidian | on | Through Termux, into the vault's phone folder (Documents/obsidian-dashboard/phone): note, todo and buy in the dock, a brain dump as said and sorted, and its notes and to-dos. |
| Notes & screen time | Rules in the vault | off | Your “when…” rules and the app rules as lines in phone/Rules.md. What you change there, on any computer, holds on the phone after the next sync, and the other way round. A line TN-HUD can't read is reported and changes nothing. |
| Notes & screen time | Minutes a day, for each kind of app | 60 min for social, video and games; 30 for news | A daily budget for social, video, games, news and the rest. |
| Kitchen, music & games | Rewind | on | Every track that plays for half its length (or 4 minutes) is logged on the phone, never sent: stats under search “rewind”, and on Fridays from 18:00 an album you loved and haven't played in 6 months. |
| Kitchen, music & games | In season and markets | on | What grows in Germany this month, and the markets and Asian grocers within 5 km of home (OpenStreetMap, asked once with home rounded to about 5 km); near an open one with something on the shopping list, a nudge. |

### Places & outdoors

| Card | Switch | Default | What it does |
|---|---|---|---|
| Places | Loud outside work | on | When you leave work (more than 200 m from it), the ringer goes back to sound (not silent or vibrate; the volume stays as it is). Only on the way out: silencing the phone elsewhere still sticks. |
| Places | Notice arrivals at once | on | Android watches a 200 m circle round each place and wakes TN-HUD when you cross it, so a place's profile and the carry check don't wait for you to open the phone. State:  . |
| Places | Commute | on | TN-HUD learns the stop you leave from and when, per weekday. On those mornings the lock screen shows its next departures before you leave, and a notification warns when they run late. |
| Places | Tomorrow card | on | From 19:00 the home and lock screen show tomorrow: the first event, when you usually leave, overlapping events, what to wear and rain when you leave, and the first free hour. Needs calendar access. |
| Places | Live Updates | on | Kitchen timers, a focus session and the way to an event (from half an hour before you have to leave) count down in Android's Live Updates: Samsung's Now Bar, the lock screen and its status bar. Needs Android 16. |
| Places | Leave-by alert | on | A notification "Leave in 6 min" for the next connection to your destination, at home and at work: the departure minus the walk to the stop. Needs a destination (below, or guessed from the time) in Norway or Baden-Württemberg. |
| Weather & location | Live location | off | Approximate location, passive first; the saved city is the fallback. |
| Paths & the world around | Paths and climbing | on | Walks, runs and rides are recorded as paths (GPS while you move, nothing sent anywhere), and the barometer counts the metres you climb. Kept 90 days. |
| Paths & the world around | Clean paths | on | Each path smoothed (a Kalman filter: GPS jumps ignored, the wobble taken out) and put on the streets and paths it went along (a hidden Markov model over OpenStreetMap’s streets), for true distances and the explorer’s cells. |
| Paths & the world around | Signal map | on | Each minute with a good location, the mobile signal's strength is logged when you've moved 40 m (on the phone only, a year): search “signal map” for it kriged between the samples, and the best spot near you for a call. |
| Paths & the world around | Room sense | on | At home, with the screen on, which room you're in from the Wi-Fi signals (k-nearest neighbours over the rooms you taught under search “room sense”): a room can open an app on unlock or start focus. |
| Paths & the world around | Summit log | on | Peaks your recorded walks reach (within 50 m of OpenStreetMap's peaks, the peak finder's list) are logged with the date and the metres climbed, with a note after the walk; peaks passed within 400 m are near misses (search “summits”). |
| Paths & the world around | Turn back by | on | On a walk being recorded, after 45 minutes and 1 km out: when to turn round to be back before dusk the way you came, at your own pace (with the climbing back). A note 30 minutes before, and a long buzz when it's time. |
| Photo Assist | Postcards | on | The day after a trip, its photos: pick one and the on-device model writes a few lines from the trip; send it as a postcard (the photo on card, a stamp and a postmark, saved to Pictures/TN-HUD) or as the photo with the text, with WhatsApp, Signal or anything else. |
| Photo Assist | Fujifilm camera | on | A film-simulation recipe for the light outside now and a light meter (search “film recipe”, “light meter”), a weekly photo assignment with the side quest, a note when Fujifilm puts out new X-T50 firmware, and the camera kit on trip packing lists when you've shot with it in the last 60 days. |
| Photo Assist | Where each photo was taken | on | The camera has no GPS: when its JPEGs (DSCF…) reach the phone, TN-HUD finds where you were at each shutter time from your paths and a light log of the phone's position (kept 60 days, on the phone only) and, after Android asks you once per batch, writes it into the photos, so Samsung Gallery shows them on its map. |
| Photo Assist | Stars tonight | on | On the Photo Assist page: tonight's dark, moonless and clear hours, when the Milky Way's core is up, and the longest exposure before stars trail (NPF rule for the X-T50); a note from 15:00 when an hour or more is clear. |

### Devices & calls

| Card | Switch | Default | What it does |
|---|---|---|---|
| Devices | Device batteries | on | Bluetooth devices with the phone (earbuds, watch, car) and their batteries, and where and when the usual ones were last seen. Kept on the phone only. |
| Devices | Carry check | on | A minute after you leave home Wi-Fi, TN-HUD looks for your usual devices (connected, or found in a short Bluetooth scan) and warns on the lock screen about any that aren't with you. |
| Headphones | Morning radio | on | The first time Bluetooth headphones connect between 05:00 and 11:00, a one-minute briefing read aloud: weather and what to wear, your first event, bins, bills, trips, this week's side quest; written by the on-device model as a radio host when Ask is on. |
| Headphones | Messages in your ears | on | With headphones on and the screen off, new messages are read out quietly (“Anna on WhatsApp: running ten minutes late”); music ducks under them, a press on the headphones stops it. |
| Watch | Time by touch | off | With the screen off, press volume down twice quickly: the phone buzzes the time to the nearest quarter hour, a long pulse for each hour (1–12), then a short one per quarter. |
| Sensors | Pocket awareness | on | Proximity covered and dark: pop-ups wait, the lock screen draws nothing and ignores touches. |
| Sensors | Ready when picked up | on | Samsung's pick-up sensor: now and the apps for now are worked out before you unlock. |
| Sensors | Steadier taps | on | When your hand shakes (cold, walking, tired), tiles take taps that land just beside them. The motion sensor runs only while a finger is on the screen. |
| Phone & calls | Caller context | on | The call screen shows their last message, an event in the next week with their name in it, and when you last spoke; an unknown number is labelled from your own call history (declined or cut short three times: likely spam). |
| Phone & calls | TN-HUD as the phone app | off | Dialler (keypad with contact suggestions, recent calls, contacts) and the full call screen on the thread: pull the light up to answer or down to decline, mute, speaker / Bluetooth, keypad, hold, add, proximity screen-off. |
| Phone & calls | Numbers you keep refusing | Silence | A number not in your contacts that you declined or cut short three times or more, and never called or talked to: labelled on the call screen, silenced before the phone rings, or declined. It stays in the call log. |
| Phone & calls | Call screen on the thread | off | Incoming calls of another phone app full screen, as a row of the thread: pull the light up to answer, down to decline. Asks for phone, call log and answer-calls access; needs the TN-HUD pull-down service. |

### Security & permissions

| Card | Switch | Default | What it does |
|---|---|---|---|
| Security | Privacy alerts | on | A subtle dot in the status bar while any app has the camera or the microphone open. |
| Security | Security checks in Termux | on | Every six hours, when Termux allows TN-HUD to run commands: new devices on your Wi-Fi (nmap), the VPN leaking through your own provider, a pinned site signed by another issuer (openssl), and files that start things in Termux changing (sha256sum). |

### System

| Card | Switch | Default | What it does |
|---|---|---|---|
| One UI takeovers | Status bar | off | One UI's icons, clock and notification icons off: TN-HUD's status bar is the only one. |
| One UI takeovers | Shade and quick settings | off | Pulling down opens TN-HUD's panel only (needs the pull-down service on; if it stops, One UI's shade comes back). |
| One UI takeovers | Notification pop-ups | off | One UI's pop-ups off at the source; TN-HUD's notification cards take their place. |
| One UI takeovers | Recents screen | off | Swipe up and hold does nothing; use TN-HUD's switcher (edge swipe or along the status bar). |
| One UI takeovers | Swipe up and hold → TN-HUD switcher | off | Replaces One UI's recents gesture (recents is switched off with it). TN-HUD reads the touchscreen's raw coordinates through Shizuku to spot the gesture; nothing else. A quick swipe up still goes home. |
| One UI takeovers | Volume on the thread | off | In place of One UI's volume pop-up: a piece of the thread at the right edge, lit up to how loud it is. Slide along it to set it; tap the words for music, ringing, alarm and call, a line each. |
| One UI takeovers | OLED neon edge pulse | off | Replaces Samsung Edge Lighting with a 2.5 dp chamfered perimeter pulse in the notifying app's Tokyo Night colour when a notification card drops in. |
| One UI takeovers | Tokyo Night toast mirror | off | Mirrors system toasts in TN-HUD's chamfered pure-black mono pill at the bottom of the screen. |
| One UI takeovers | S-Pen detach quick sheet | on | Shows a compact Tokyo Night action sheet when you pull out the S-Pen. |
| TN-HUD screen saver | Face | Nightstand & desk | Life: Conway's Game of Life where every notification drops a glider in its app's colour; tap to drop one yourself. Paths: Dijkstra, A* and greedy search racing over your own streets from home to a corner (tap for another). |

### Backup & about

| Card | Switch | Default | What it does |
|---|---|---|---|
| Updates | Install without asking | on | With Shizuku allowed, an update you start with Install goes in as the shell does it, with no Android question (not on a call, not under 20 % battery unless charging). Otherwise Android asks as before. |
| Updates | Check for updates | on | Every 6 hours: a notification when a new version is out, once per version. Tap it to see what changed and install. |
| Home on your PC | Serve the home rows | off | Opens a port on the phone's home Wi-Fi address that answers only someone with the key. |
| Scripts | Let scripts in Termux talk to TN-HUD | off | Whoever has the key can do anything TN-HUD's actions can. |
| Backup | Include what TN-HUD learnt | on | Places, trips, sleep, habits, the notification filter, Wi-Fi and cell maps, climbing and your recorded paths go into the backup too, so a new install keeps them. Off: settings only. |
