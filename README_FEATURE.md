# Tide + Reply Thread (Telegram Android)

Both features in one build. When the down button brings you back along a reply thread, the thread runs backwards
and its water flows back into the glass with it.

# Tide (Telegram Android)

The "scroll to bottom" button becomes a glass of water. Its level is the number of unread messages, it sloshes
with the phone, it fills drop by drop when you open a chat, and you can pull the water out of it like a liquid
column and pour it to jump to the unread messages.

## What you see
- **Water level = unread count.** A few messages give a little water, about 50 fill the glass.
- **Fill on entering a chat.** Open a chat with unread messages and the empty glass is filled by one droplet
  per message. The counter counts up with the drops, the duration is capped at 7 s, the last drop ends with a
  surge, a light ring and a haptic confirm. Can be turned off in *Settings > Chat Settings > Tide fill animation*.
- **Tilt.** The surface follows the accelerometer: an area-conserving tilted plane, a damped wave field that
  overshoots and sloshes, a second lagging layer, meniscus at the glass wall, foam on fast waves, bubbles and a
  moving caustic.
- **Live messages.** A new message while you are in the chat drops into the glass with a small crown splash.
- **Pull to pour.** Drag the glass up (and sideways). The water stretches into a column: a chain of masses that
  lags and whips behind the finger, travelling width ripples, a pinching neck that sheds satellite drops, and a
  blob at the tip. Haptic ticks while stretching and a stronger one at the mark. Release past the mark and the column
  shatters into spray while the chat scrolls to the unread messages. Release early and the water falls back.
- A plain tap still just scrolls down.

## Rendering
- Physics runs on the CPU in `TideView` (fixed 1/120 s step, no allocations in draw).
- **OpenGL ES 3.0** (`TideGLView` + `assets/tide.frag`): rays are traced through a hollow glass sphere with water
  (refraction at every wall, total internal reflection at the surface, Fresnel reflections, dispersion, absorption),
  refracting a low-resolution snapshot of the chat behind the button, with foam, beads and running drops, a focused
  caustic and light shafts. The liquid outside the glass is a metaball field. If EGL, the context or the shader
  fail, the Canvas path in `TideView` takes over automatically.
- An empty or almost empty glass breathes softly; a new live message lands with a light haptic tick.
- Colours come from the current theme (`key_chat_messagePanelSend`).

## Files
- `Components/chat/buttons/TideView.java`: state, physics, entry animation, Canvas fallback, snapshot for GL.
- `Components/chat/buttons/TideGLView.java`: EGL/GLES3 renderer; `assets/tide.frag`: the shader.
- `Components/chat/buttons/ChatActivityBlurredRoundPageDownButton.java`: pull gesture (works whether or not a
  child consumed ACTION_DOWN), counter hand-off during the fill animation.
- `Components/chat/layouts/ChatActivitySideControlsButtonsLayout.java`: bigger flask (68 dp), no clipping.
- `ChatActivity.java` (side layout width), `ThemeActivity.java` + `SharedConfig.java` (the setting).

## Build and try
`.github/workflows/build-apk.yml` builds an arm64 debug APK on GitHub Actions (package `org.telegram.messenger.dxrk`,
so it installs next to the official app). Open a chat with unread messages; scroll up so the glass appears.

Based on DrKLO/Telegram (GPLv2).

# Reply Thread (Telegram Android)

Tapping a reply quote no longer just jumps. A thread of light grows out of the quote, travels through the left
gutter of the chat and ties itself to the original message while the list scrolls there. Pressing the ↓ button
after a jump runs the thread backwards, from the original to the message you came from.

## What you see
- **Living rope.** The thread is a damped wave on a cubic Bézier guide (36 nodes, fixed 1/120 s step) with bending
  stiffness, viscosity and inertia taken from the real motion of the anchors. Flinging the list makes it sway,
  and a soft limit keeps it hugging the gutter on long scrolls.
- **Tie-off.** When the head arrives and the list has settled, a snap wave runs back along the thread, a knot pops on a
  spring, two rings pulse, 14 sparks fly and a haptic tick fires.
- **Reverse thread.** The ↓ return button plays the same effect from the original back to the source.
- **Chain mini-map.** A thin rail on the right edge shows the whole reply chain (up to 8 messages) as dots plus the
  current viewport, so you can see where you are in a long conversation.
- Colours come from the current theme (`key_chat_messagePanelSend`); no allocations in `draw`.

## Files
- `TMessagesProj/src/main/java/org/telegram/ui/Components/ReplyThreadDrawer.java`: all logic and rendering
  (not a View; it draws on top of the chat list).
- `TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java`: integration (~40 lines):
  1. field `replyThreadDrawer`;
  2. `replyThreadDrawer.draw(canvas)` at the end of the chat list `dispatchDraw`;
  3. `replyThreadDrawer.onScrolled(dy)` in the scroll listener;
  4. `startReplyThread(cell, id)` in `didPressReplyMessage` (same-chat branch) plus its helper with the
     `ChainProvider` that supplies the reply chain and viewport;
  5. `startReverse(id)` in `onPageDownClicked()` when returning to a message.

## How it works
Both ends are looked up among visible cells by message id on every frame, so the thread stays glued to the
messages even during the fast-scroll animation (RecyclerAnimationScrollHelper moves cells with translation). If a
message is off-screen the end runs off the edge and the source is extrapolated from `dy`.

## Build and try
`.github/workflows/build-apk.yml` builds an arm64 debug APK on GitHub Actions (package `org.telegram.messenger.dxrk`,
so it installs next to the official app). Open any chat with replies and tap a quote.

Based on DrKLO/Telegram (GPLv2).
