package org.telegram.ui.Wthih;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.Toast;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.DialogsActivity;

import java.io.File;
import java.io.FileOutputStream;

/** Sends a finished picture to chats the user picks. */
public final class WthihShare {

    private WthihShare() {
    }

    static File save(Bitmap bitmap) {
        File file = new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE), "wthih_" + System.currentTimeMillis() + ".png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            return file;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    public static void sendImage(BaseFragment from, String path, String caption) {
        Bundle args = new Bundle();
        args.putBoolean("onlySelect", true);
        args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_FORWARD);
        DialogsActivity picker = new DialogsActivity(args);
        final int account = from.getCurrentAccount();
        picker.setDelegate((fragment, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
            // A caption typed in the picker replaces the ready one.
            final String text = message != null && message.length() > 0 ? message.toString() : caption;
            for (MessagesStorage.TopicKey key : dids) {
                MessageObject topicStart = null;
                if (key.topicId != 0) {
                    TLRPC.TL_forumTopic topic = AccountInstance.getInstance(account).getMessagesController().getTopicsController().findTopic(-key.dialogId, key.topicId);
                    if (topic != null && topic.topicStartMessage != null) {
                        topicStart = new MessageObject(account, topic.topicStartMessage, false, false);
                    }
                }
                SendMessagesHelper.prepareSendingPhoto(AccountInstance.getInstance(account), path, null, key.dialogId,
                        topicStart, topicStart, null, text, null, null, null, 0, null, notify, scheduleDate, 0, null);
            }
            Toast.makeText(fragment.getParentActivity(), "Отправляю", Toast.LENGTH_SHORT).show();
            fragment.finishFragment();
            return true;
        });
        from.presentFragment(picker);
    }
}
