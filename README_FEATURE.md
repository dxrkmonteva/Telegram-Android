# What the hell is here?

A button in a chat that explains what is going on in it, using your own Gemini API key.

- Tones: calm, cheeky (default), optional swearing; facts stay neutral.
- Tap: unread messages. Long press: last 100 or 500, today, a date range, saved results, settings.
- Exact range: message menu → "Разобрать отсюда", then "Разобрать до сюда" on another message.
- Result: summary and sections; tap an item to jump to its source message. Ask follow-up questions.
- One analysis per chat at a time. Results are stored on the phone and reused; long chats are split
  into blocks so unchanged parts are not sent again.
- Voice messages are transcribed (once, cached); photos and files are not read yet.
- Long press a chat in the list to analyse it without opening; results can be shared
  as an evidence board, a medical card of the chat, or text, optionally with names hidden. Not available in secret chats or chats that forbid saving content.

Message texts are sent to Google Gemini only when you start an analysis or ask a question.
On the free Gemini tier Google may use them to improve its products.

## Animations, nominations and history

- "Red thread" intro on the first opening (settings: play it on every opening).
- A quill writes the title while the analysis runs; a fresh analysis assembles the evidence board before it is shown (settings: animations).
- Up to three joke nominations, made by the same request as the analysis.
- Chaos level history of the chat, counted on the device from saved analyses.

Fonts: UnifrakturMaguntia, Marck Script, Rubik Distressed, Caveat, PT Mono (SIL OFL, licences next to the files).

## Case file interface

- The analysis opens as a case folder: paper pages, bookmark tabs and an animated chaos meter.
- The menu is a grid of tiles; sharing shows thumbnails of both pictures.
- Interrogation: questions answered in the chosen tone, with the messages quoted as evidence.
- "Who is right?": mark an argument from the message menu and get a verdict (one request).
- Hall of fame: nominations counted over the saved analyses of a chat.
- A counter of Gemini requests sent today.

## Winter (switch in the settings)

- Frost over a freshly made case, wiped with a finger.
- Snow settles on the evidence board; shake or swipe to clear it.
- Ice and steam on the chaos meter.
- "The case of the year", counted from saved analyses; can be sent as a picture or text.

## Extras

- Own calendar for picking a date range.
- Personal file on a participant: counted on the phone from the last 1000 messages.
- New Year predictions: one request, saved on the phone and reopened for free.
- Joke lie detector in the message menu: one request per message, cached.

- Ask the archive: one request picks search words, Telegram searches the chat, a second answers with links to messages.
- "What to reply?" in the message menu: three variants, a tap puts one into the input field; nothing is sent.
- Case on two people: who starts talking, reply time, questions left hanging (counted on the phone), optional one-request conclusion.
- Briefing: one request about the unread messages of up to 10 most recent chats; secret and no-forward chats are left out.


## Own archive

- Choose private chats, groups and channels and a date range; the message count, rough time and size are shown before the download.
- Text is kept compressed, photos as Telegram's tiny previews plus full copies of the newest ones (0, 50, 200, 500 or all). Videos, voices and files stay as a short description.
- Pause and resume, Wi-Fi only option, later runs add new messages.
- Keeps downloading in the background (foreground service with a progress notification); live numbers of what is done and left.
- "Ask the archive" has a switch: ordinary (Telegram's search) or own archive (word endings and typos, ranked on the phone).
- Chats with forwarding forbidden and secret chats are left out.

## Search by meaning

- Prepared per archived chat (Gemini embeddings, gemini-embedding-2): the chat is cut into short pieces, newest first; one byte per vector number is kept on the phone. Stops at the daily limit and goes on later.
- Optional search over photos by meaning (a chosen number of the newest full copies per chat). Channels are offered only with their switch on.
- "Ask the archive" has a third mode: by meaning and words at once, the answer starts with the gist and may look at the closest photos.
- "What to reply?" has Ordinary and Smart: Smart reads the last 1000 messages, states the gist and writes in the user's manner, with similar earlier situations from the archive.

## Detailed answers

- "Подробнее" under the report, under answers to questions, archive answers and the smart reply's gist asks again for a long answer (one more request).
- The "Всегда подробно" setting makes those long from the start.
- The bold tone with swearing is a bit ruder; serious topics stay calm.
