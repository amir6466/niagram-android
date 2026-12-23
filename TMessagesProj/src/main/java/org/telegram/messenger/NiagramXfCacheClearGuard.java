package org.telegram.messenger;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.SQLite.SQLiteDatabase;

/** Read-only admission for the opt-in cleaner. Native storage queue owns the check and cleanup. */
public final class NiagramXfCacheClearGuard {
    public static final String PENDING="pending",LOCAL="local_data",UNAVAILABLE="unavailable";
    static final String[] PENDING_SQL={
        "SELECT 1 FROM messages_v2 WHERE mid IS NULL OR mid<=0 OR send_state IS NULL OR send_state<>0 OR (mid & 1879048192)=1610612736 LIMIT 1",
        "SELECT 1 FROM messages_topics WHERE mid IS NULL OR mid<=0 OR send_state IS NULL OR send_state<>0 OR topic_id IS NULL OR topic_id<0 OR (mid & 1879048192)=1610612736 LIMIT 1",
        "SELECT 1 FROM scheduled_messages_v2 WHERE mid IS NULL OR mid<=0 OR send_state IS NULL OR send_state<>0 OR (mid & 1879048192)=1610612736 LIMIT 1",
        "SELECT 1 FROM quick_replies_messages WHERE mid IS NULL OR mid<=0 OR send_state IS NULL OR send_state<>0 OR topic_id IS NULL OR topic_id<=0 OR (mid & 1879048192)=1610612736 LIMIT 1",
        "SELECT 1 FROM welcome_messages WHERE mid IS NULL OR mid<=0 OR send_state IS NULL OR send_state<>0 OR (mid & 1879048192)=1610612736 LIMIT 1"
    };
    static final String[] LOCAL_SQL={
        "SELECT 1 FROM ephemeral_messages LIMIT 1",
        "SELECT 1 FROM welcome_messages LIMIT 1",
        "SELECT 1 FROM business_replies LIMIT 1",
        "SELECT 1 FROM widget_state LIMIT 1",
        "SELECT 1 FROM messages_v2 WHERE COALESCE(ttl,0)<>0 OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM messages_topics WHERE COALESCE(ttl,0)<>0 OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM scheduled_messages_v2 WHERE COALESCE(ttl,0)<>0 LIMIT 1",
        "SELECT 1 FROM quick_replies_messages WHERE COALESCE(ttl,0)<>0 LIMIT 1",
        "SELECT 1 FROM media_v4 WHERE uid IS NULL OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM media_counts_v2 WHERE uid IS NULL OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM media_topics WHERE uid IS NULL OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM media_counts_topics WHERE uid IS NULL OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM media_holes_topics WHERE uid IS NULL OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM saved_dialogs WHERE did IS NULL OR (did>0 AND (did & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM topics WHERE did IS NULL OR (did>0 AND (did & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM chat_pinned_v2 WHERE uid IS NULL OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM chat_pinned_count WHERE uid IS NULL OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM dialog_photos WHERE uid IS NULL OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM dialog_photos_count WHERE uid IS NULL OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1",
        "SELECT 1 FROM widget_heights WHERE uid IS NULL OR (uid>0 AND (uid & 4611686018427387904)<>0) LIMIT 1"
    };
    private NiagramXfCacheClearGuard(){}
    public static String check(SQLiteDatabase database){
        if(database==null)return UNAVAILABLE;
        try{for(String sql:PENDING_SQL)if(hasRow(database,sql))return PENDING;for(String sql:LOCAL_SQL)if(hasRow(database,sql))return LOCAL;return null;}
        catch(Exception unreadable){return UNAVAILABLE;}
    }
    private static boolean hasRow(SQLiteDatabase database,String sql)throws Exception{
        SQLiteCursor cursor=null;try{cursor=database.queryFinalized(sql);return cursor.next();}finally{if(cursor!=null)cursor.dispose();}
    }
}
