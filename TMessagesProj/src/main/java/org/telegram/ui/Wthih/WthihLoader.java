package org.telegram.ui.Wthih;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Reads chat history straight from Telegram, without touching the open chat. Runs on a worker thread. */
final class WthihLoader {

    static final int LIMIT = 3000;

    static final class Result {
        final List<WthihCore.Msg> messages = new ArrayList<>();
        boolean truncated;
    }

    private WthihLoader() {
    }

    static Result load(int account, long dialogId, long topicId, WthihRange range, AtomicBoolean cancelled) throws Exception {
        Result result = new Result();
        Map<Long, String> names = new HashMap<>();
        TLRPC.User me = UserConfig.getInstance(account).getCurrentUser();
        String myName = me == null ? null : UserObject.getPublicUsername(me);
        long myId = UserConfig.getInstance(account).getClientUserId();
        int max = range.maxCount > 0 ? range.maxCount : LIMIT;
        int offsetId = range.toId > 0 ? range.toId + 1 : 0;
        int offsetDate = range.toDate;
        boolean done = false;

        while (!done) {
            if (cancelled.get()) {
                throw new InterruptedException();
            }
            TLRPC.messages_Messages page = request(account, dialogId, topicId, offsetId, offsetDate, 0, 100, cancelled);
            if (page.messages.isEmpty()) {
                break;
            }
            for (TLRPC.User user : page.users) {
                names.put(user.id, UserObject.getUserName(user));
            }
            for (TLRPC.Chat chat : page.chats) {
                names.put(-chat.id, chat.title);
            }
            AndroidUtilities.runOnUIThread(() -> {
                MessagesController.getInstance(account).putUsers(page.users, false);
                MessagesController.getInstance(account).putChats(page.chats, false);
            });
            for (TLRPC.Message message : page.messages) {
                if (range.afterId > 0 && message.id <= range.afterId
                        || range.fromId > 0 && message.id < range.fromId
                        || range.fromDate > 0 && message.date < range.fromDate) {
                    done = true;
                    break;
                }
                if (range.toDate > 0 && message.date >= range.toDate) {
                    continue;
                }
                // The "General" topic has no history of its own: it is what is left outside other topics.
                if (topicId == 1 && message.reply_to != null && message.reply_to.forum_topic) {
                    continue;
                }
                WthihCore.Msg m = convert(message, dialogId, topicId, names, myId, myName);
                if (m == null) {
                    continue;
                }
                if (m.voiceId != 0) {
                    String transcript = WthihStore.transcript(m.voiceId);
                    if (transcript != null) {
                        WthihCore.applyVoice(m, transcript);
                    }
                }
                result.messages.add(m);
                if (result.messages.size() >= max) {
                    result.truncated = range.maxCount == 0;
                    done = true;
                    break;
                }
            }
            offsetId = page.messages.get(page.messages.size() - 1).id;
            offsetDate = 0;
        }
        Collections.reverse(result.messages);

        Map<Integer, WthihCore.Msg> byId = new HashMap<>();
        for (WthihCore.Msg m : result.messages) {
            byId.put(m.id, m);
        }
        for (WthihCore.Msg m : result.messages) {
            WthihCore.Msg parent = byId.get(m.replyTo);
            if (parent != null && parent.out && !m.out) {
                m.mentionsMe = true;
            }
        }
        return result;
    }

    /** One message of a history page as it came, and as it reads; the latter is null for service messages. */
    static final class Item {
        TLRPC.Message raw;
        WthihCore.Msg message;
    }

    /** One page of up to a hundred messages older than offsetId, or than offsetDate, newest first. */
    static List<Item> page(int account, long dialogId, long topicId, int offsetId, int offsetDate, AtomicBoolean cancelled) throws Exception {
        TLRPC.messages_Messages page = request(account, dialogId, topicId, offsetId, offsetDate, 0, 100, cancelled);
        Map<Long, String> names = new HashMap<>();
        for (TLRPC.User user : page.users) {
            names.put(user.id, UserObject.getUserName(user));
        }
        for (TLRPC.Chat chat : page.chats) {
            names.put(-chat.id, chat.title);
        }
        TLRPC.User me = UserConfig.getInstance(account).getCurrentUser();
        String myName = me == null ? null : UserObject.getPublicUsername(me);
        long myId = UserConfig.getInstance(account).getClientUserId();
        List<Item> result = new ArrayList<>();
        for (TLRPC.Message message : page.messages) {
            Item item = new Item();
            item.raw = message;
            item.message = convert(message, dialogId, topicId, names, myId, myName);
            if (item.message != null && item.message.voiceId != 0) {
                String transcript = WthihStore.transcript(item.message.voiceId);
                if (transcript != null) {
                    WthihCore.applyVoice(item.message, transcript);
                }
            }
            result.add(item);
        }
        return result;
    }

    /** How many messages the chat holds between two moments (zero for no limit), as Telegram counts them. */
    static int count(int account, long dialogId, int from, int to, AtomicBoolean cancelled) throws Exception {
        TLRPC.messages_Messages all = request(account, dialogId, 0, 0, to, 0, 1, cancelled);
        int total = Math.max(all.count, all.messages.size());
        int newer = to > 0 ? all.offset_id_offset : 0;
        if (from > 0) {
            TLRPC.messages_Messages start = request(account, dialogId, 0, 0, from, 0, 1, cancelled);
            if (start.offset_id_offset > 0) {
                return Math.max(0, start.offset_id_offset - newer);
            }
        }
        return Math.max(0, total - newer);
    }

    private static TLRPC.TL_messages_search photoSearch(int account, long dialogId, int from, int to) {
        TLRPC.TL_messages_search request = new TLRPC.TL_messages_search();
        request.peer = MessagesController.getInstance(account).getInputPeer(dialogId);
        request.q = "";
        request.filter = new TLRPC.TL_inputMessagesFilterPhotos();
        request.min_date = from;
        request.max_date = to;
        return request;
    }

    /** A page of messages with photos, newest first, starting below offsetId. */
    static List<TLRPC.Message> photos(int account, long dialogId, int offsetId, int from, int to, AtomicBoolean cancelled) throws Exception {
        TLRPC.TL_messages_search request = photoSearch(account, dialogId, from, to);
        request.offset_id = offsetId;
        request.limit = 100;
        return send(account, request, cancelled).messages;
    }

    static int countPhotos(int account, long dialogId, int from, int to, AtomicBoolean cancelled) throws Exception {
        TLRPC.TL_messages_search request = photoSearch(account, dialogId, from, to);
        request.limit = 1;
        TLRPC.messages_Messages result = send(account, request, cancelled);
        return Math.max(result.count, result.messages.size());
    }

    private static final int HITS_PER_QUERY = 8, MAX_HITS = 14;

    /** Messages around the places where Telegram's own search finds any of the words, oldest first. */
    static List<WthihCore.Msg> search(int account, long dialogId, long topicId, List<String> queries, AtomicBoolean cancelled) throws Exception {
        List<List<Integer>> found = new ArrayList<>();
        for (String query : queries) {
            TLRPC.TL_messages_search request = new TLRPC.TL_messages_search();
            request.peer = MessagesController.getInstance(account).getInputPeer(dialogId);
            request.q = query;
            request.filter = new TLRPC.TL_inputMessagesFilterEmpty();
            request.limit = HITS_PER_QUERY;
            if (topicId > 1) {
                request.top_msg_id = (int) topicId;
                request.flags |= 2;
            }
            List<Integer> ids = new ArrayList<>();
            for (TLRPC.Message message : send(account, request, cancelled).messages) {
                ids.add(message.id);
            }
            found.add(ids);
        }
        // Take hits from each word in turn, so one common word does not crowd out the others.
        List<Integer> hits = new ArrayList<>();
        for (int i = 0; i < HITS_PER_QUERY && hits.size() < MAX_HITS; i++) {
            for (List<Integer> ids : found) {
                if (i < ids.size() && hits.size() < MAX_HITS && !hits.contains(ids.get(i))) {
                    hits.add(ids.get(i));
                }
            }
        }
        java.util.TreeMap<Integer, WthihCore.Msg> result = new java.util.TreeMap<>();
        Map<Long, String> names = new HashMap<>();
        TLRPC.User me = UserConfig.getInstance(account).getCurrentUser();
        String myName = me == null ? null : UserObject.getPublicUsername(me);
        long myId = UserConfig.getInstance(account).getClientUserId();
        for (int id : hits) {
            if (result.containsKey(id)) {
                continue;
            }
            // Three messages on either side of the hit.
            TLRPC.messages_Messages page = request(account, dialogId, topicId, id, 0, -4, 7, cancelled);
            for (TLRPC.User user : page.users) {
                names.put(user.id, UserObject.getUserName(user));
            }
            for (TLRPC.Chat chat : page.chats) {
                names.put(-chat.id, chat.title);
            }
            for (TLRPC.Message message : page.messages) {
                WthihCore.Msg m = convert(message, dialogId, topicId, names, myId, myName);
                if (m == null) {
                    continue;
                }
                if (m.voiceId != 0) {
                    String transcript = WthihStore.transcript(m.voiceId);
                    if (transcript != null) {
                        WthihCore.applyVoice(m, transcript);
                    }
                }
                result.put(m.id, m);
            }
        }
        return new ArrayList<>(result.values());
    }

    private static TLRPC.messages_Messages request(int account, long dialogId, long topicId, int offsetId, int offsetDate, int addOffset, int limit, AtomicBoolean cancelled) throws Exception {
        TLObject request;
        TLRPC.InputPeer peer = MessagesController.getInstance(account).getInputPeer(dialogId);
        if (topicId > 1) {
            TLRPC.TL_messages_getReplies r = new TLRPC.TL_messages_getReplies();
            r.peer = peer;
            r.msg_id = (int) topicId;
            r.offset_id = offsetId;
            r.offset_date = offsetDate;
            r.add_offset = addOffset;
            r.limit = limit;
            request = r;
        } else {
            TLRPC.TL_messages_getHistory r = new TLRPC.TL_messages_getHistory();
            r.peer = peer;
            r.offset_id = offsetId;
            r.offset_date = offsetDate;
            r.add_offset = addOffset;
            r.limit = limit;
            request = r;
        }
        return send(account, request, cancelled);
    }

    private static TLRPC.messages_Messages send(int account, TLObject request, AtomicBoolean cancelled) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        TLObject[] response = new TLObject[1];
        String[] error = new String[1];
        int id = ConnectionsManager.getInstance(account).sendRequest(request, (res, err) -> {
            response[0] = res;
            error[0] = err == null ? null : err.text;
            latch.countDown();
        });
        long deadline = System.currentTimeMillis() + 60000;
        while (!latch.await(200, TimeUnit.MILLISECONDS)) {
            if (cancelled.get() || System.currentTimeMillis() > deadline) {
                ConnectionsManager.getInstance(account).cancelRequest(id, true);
                if (cancelled.get()) {
                    throw new InterruptedException();
                }
                throw new IOException("Telegram не ответил. Проверь соединение.");
            }
        }
        if (!(response[0] instanceof TLRPC.messages_Messages)) {
            throw new IOException("Не удалось загрузить сообщения: " + error[0]);
        }
        return (TLRPC.messages_Messages) response[0];
    }

    private static WthihCore.Msg convert(TLRPC.Message message, long dialogId, long topicId, Map<Long, String> names, long myId, String myName) {
        if (message instanceof TLRPC.TL_messageService || message instanceof TLRPC.TL_messageEmpty) {
            return null;
        }
        WthihCore.Msg m = new WthihCore.Msg();
        m.id = message.id;
        m.date = message.date;
        long sender = message.from_id != null ? MessageObject.getPeerId(message.from_id) : dialogId;
        String name = names.get(sender);
        m.sender = name == null ? "Без имени" : name;
        m.out = message.out || sender == myId;
        if (message.reply_to != null && message.reply_to.reply_to_msg_id != topicId) {
            m.replyTo = message.reply_to.reply_to_msg_id;
        }
        String text = message.message == null ? "" : message.message;
        m.mentionsMe = message.mentioned && !m.out;
        for (TLRPC.MessageEntity entity : message.entities) {
            boolean inside = entity.offset >= 0 && entity.length > 0 && entity.offset + entity.length <= text.length();
            if (entity instanceof TLRPC.TL_messageEntityTextUrl) {
                m.links.add(entity.url);
            } else if (entity instanceof TLRPC.TL_messageEntityUrl && inside) {
                m.links.add(text.substring(entity.offset, entity.offset + entity.length));
            } else if (entity instanceof TLRPC.TL_messageEntityMention && inside && myName != null) {
                if (text.substring(entity.offset, entity.offset + entity.length).equalsIgnoreCase("@" + myName)) {
                    m.mentionsMe = !m.out;
                }
            } else if (entity instanceof TLRPC.TL_messageEntityMentionName && ((TLRPC.TL_messageEntityMentionName) entity).user_id == myId) {
                m.mentionsMe = !m.out;
            }
        }
        m.source = message;
        m.text = describeMedia(message.media, text, m);
        return m.text.isEmpty() ? null : m;
    }

    private static String describeMedia(TLRPC.MessageMedia media, String text, WthihCore.Msg m) {
        String kind = null;
        if (media instanceof TLRPC.TL_messageMediaPhoto) {
            kind = "[фото]";
        } else if (media instanceof TLRPC.TL_messageMediaPoll) {
            TLRPC.Poll poll = ((TLRPC.TL_messageMediaPoll) media).poll;
            StringBuilder b = new StringBuilder("[опрос: ").append(poll.question.text);
            for (TLRPC.PollAnswer answer : poll.answers) {
                b.append(" | ").append(answer.text.text);
            }
            kind = b.append(']').toString();
        } else if (media instanceof TLRPC.TL_messageMediaDocument && media.document != null) {
            kind = "[файл]";
            String fileName = null;
            boolean named = true;
            for (TLRPC.DocumentAttribute a : media.document.attributes) {
                if (a instanceof TLRPC.TL_documentAttributeFilename) {
                    fileName = a.file_name;
                } else if (a instanceof TLRPC.TL_documentAttributeSticker) {
                    kind = "[стикер " + a.alt + "]";
                    named = false;
                } else if (a instanceof TLRPC.TL_documentAttributeAnimated) {
                    kind = "[гиф]";
                    named = false;
                } else if (a instanceof TLRPC.TL_documentAttributeAudio && a.voice) {
                    kind = "[голосовое, " + (int) a.duration + " с" + WthihCore.NOT_TRANSCRIBED;
                    m.voice = media.document;
                    m.voiceId = media.document.id;
                    m.voiceSize = media.document.size;
                    named = false;
                } else if (a instanceof TLRPC.TL_documentAttributeVideo) {
                    kind = a.round_message ? "[видеосообщение]" : "[видео]";
                    named = !a.round_message;
                }
            }
            if (named && fileName != null) {
                kind = "[файл: " + fileName + "]";
                m.fileName = fileName;
            }
        }
        if (kind == null) {
            return text;
        }
        return text.isEmpty() ? kind : kind + " " + text;
    }
}
