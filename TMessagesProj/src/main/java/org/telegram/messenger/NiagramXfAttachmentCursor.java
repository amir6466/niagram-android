package org.telegram.messenger;
/** Stable keyset cursor for the canonical DAO's two compatible backend index tables. */
public final class NiagramXfAttachmentCursor {
    public static final long MAX_ROW=Long.MAX_VALUE>>>1;
    public static final String COLUMNS="rowid AS native_row,id,dialog,mid,path,bytes,created_at,hash,mime,";
    private NiagramXfAttachmentCursor(){}
    public static long encode(long nativeRow,boolean external){if(nativeRow<=0||nativeRow>MAX_ROW)throw new IllegalArgumentException("Archive row outside cursor bound");return nativeRow*2+(external?1:0);}
    public static long nativeRow(long cursor){if(cursor<2)throw new IllegalArgumentException("Invalid archive cursor");return cursor>>>1;}
    public static boolean external(long cursor){if(cursor<2)throw new IllegalArgumentException("Invalid archive cursor");return(cursor&1)!=0;}
    public static String union(){return "SELECT "+COLUMNS+"0 AS external FROM attachments UNION ALL SELECT "+COLUMNS+"1 AS external FROM attachment_uri_items";}
    public static String pageSql(){String where=" WHERE rowid BETWEEN 1 AND "+MAX_ROW+" AND (rowid<? OR(rowid=? AND ";return "SELECT "+COLUMNS+"0 AS external FROM attachments"+where+"0<CAST(? AS INTEGER))) UNION ALL SELECT "+COLUMNS+"1 AS external FROM attachment_uri_items"+where+"1<CAST(? AS INTEGER))) ORDER BY native_row DESC,external DESC LIMIT 51";}
    public static String[] pageArgs(long before){long row=before<=0?MAX_ROW+1:nativeRow(before);int backend=before<=0?0:external(before)?1:0;return new String[]{Long.toString(row),Long.toString(row),Integer.toString(backend),Long.toString(row),Long.toString(row),Integer.toString(backend)};}
}
