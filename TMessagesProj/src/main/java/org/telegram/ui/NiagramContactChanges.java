package org.telegram.ui;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NiagramDialogFlags;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

final class NiagramContactChanges {
    private static final String OWNER = "niagramContactChangesOwner";
    private static final String LOGIN = "niagramContactChangesLogin";
    private static final String SNAPSHOT = "niagramContactChangesSnapshot";
    private static final String EVENTS = "niagramContactChangesEvents";
    private static final int MAX_EVENTS = 50;

    private final int account;
    private final long owner;
    private final int loginTime;
    private final UserConfig config;

    NiagramContactChanges(int account, long owner, int loginTime) {
        this.account = account;
        this.owner = owner;
        this.loginTime = loginTime;
        config = UserConfig.getInstance(account);
    }

    boolean isEnabled() {
        if (!ownsPreferences()) {
            return false;
        }
        SharedPreferences preferences = config.getPreferences();
        return preferences.getLong(OWNER, 0) == owner && preferences.getInt(LOGIN, -1) == loginTime;
    }

    private boolean ownsPreferences() {
        return config.isClientActivated() && config.getClientUserId() == owner
                && config.loginTime == loginTime && UserConfig.selectedAccount == account;
    }

    void setEnabled(boolean enabled) {
        if (!ownsPreferences()) {
            return;
        }
        SharedPreferences.Editor edit = config.getPreferences().edit().remove(SNAPSHOT).remove(EVENTS);
        if (enabled) {
            edit.putLong(OWNER, owner).putInt(LOGIN, loginTime);
        } else {
            edit.remove(OWNER).remove(LOGIN);
        }
        edit.apply();
    }

    List<Event> refresh() {
        ArrayList<Event> visible = new ArrayList<>();
        ContactsController contacts = ContactsController.getInstance(account);
        if (!isEnabled() || !contacts.contactsLoaded) {
            return visible;
        }

        SharedPreferences preferences = config.getPreferences();
        JSONObject previous = readSnapshot(preferences);
        JSONArray history = readHistory(preferences);
        JSONObject snapshot = new JSONObject();
        JSONArray events = new JSONArray();
        Set<String> hidden = NiagramDialogFlags.snapshot(account, true);
        MessagesController messages = MessagesController.getInstance(account);
        long now = System.currentTimeMillis() / 1000L;

        for (long id : contacts.contactsDict.keySet()) {
            String key = Long.toString(id);
            if (id <= 0 || id == owner || hidden.contains(key)) {
                continue;
            }
            TLRPC.User user = messages.getUser(id);
            JSONArray before = previous.optJSONArray(key);
            if (user == null || user.min) {
                // A temporary cache miss is not a contact update.
                if (before != null) {
                    put(snapshot, key, before);
                }
                continue;
            }
            if (UserObject.isDeleted(user)) {
                continue;
            }
            JSONArray after = new JSONArray()
                    .put(displayValue(user.first_name))
                    .put(displayValue(user.last_name))
                    .put(displayValue(UserObject.getPublicUsername(user)));
            put(snapshot, key, after);
            if (before != null && !sameIdentity(before, after) && visible.size() < MAX_EVENTS) {
                Event event = new Event(key, now, before, after);
                visible.add(event);
                events.put(event.serialize());
            }
        }
        for (int index = 0; index < history.length() && visible.size() < MAX_EVENTS; index++) {
            JSONArray row = history.optJSONArray(index);
            Event event = row == null ? null : Event.parse(row);
            if (event != null && snapshot.has(event.peer)) {
                visible.add(event);
                events.put(row);
            }
        }
        if (ownsPreferences() && (!sameSnapshot(previous, snapshot) || history.length() != events.length()
                || !history.toString().equals(events.toString()))) {
            preferences.edit().putString(SNAPSHOT, snapshot.toString()).putString(EVENTS, events.toString()).apply();
        }
        return visible;
    }

    private static String displayValue(String value) {
        return value == null ? "" : value.replace('\n', ' ').replace('\r', ' ');
    }

    private static void put(JSONObject object, String key, JSONArray value) {
        try {
            object.put(key, value);
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
    }

    private static JSONObject readSnapshot(SharedPreferences preferences) {
        try {
            return new JSONObject(preferences.getString(SNAPSHOT, "{}"));
        } catch (JSONException error) {
            return new JSONObject();
        }
    }

    private static JSONArray readHistory(SharedPreferences preferences) {
        try {
            return new JSONArray(preferences.getString(EVENTS, "[]"));
        } catch (JSONException error) {
            return new JSONArray();
        }
    }

    private static boolean sameSnapshot(JSONObject first, JSONObject second) {
        if (first.length() != second.length()) {
            return false;
        }
        for (Iterator<String> keys = first.keys(); keys.hasNext();) {
            String key = keys.next();
            if (!sameIdentity(first.optJSONArray(key), second.optJSONArray(key))) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameIdentity(JSONArray first, JSONArray second) {
        return first != null && second != null
                && first.optString(0).equals(second.optString(0))
                && first.optString(1).equals(second.optString(1))
                && first.optString(2).equals(second.optString(2));
    }

    static final class Event {
        final String peer;
        final long time;
        final JSONArray before;
        final JSONArray after;

        Event(String peer, long time, JSONArray before, JSONArray after) {
            this.peer = peer;
            this.time = time;
            this.before = before;
            this.after = after;
        }

        static Event parse(JSONArray row) {
            JSONArray before = row.optJSONArray(2);
            JSONArray after = row.optJSONArray(3);
            return before == null || after == null ? null
                    : new Event(row.optString(0), row.optLong(1), before, after);
        }

        JSONArray serialize() {
            return new JSONArray().put(peer).put(time).put(before).put(after);
        }
    }
}
