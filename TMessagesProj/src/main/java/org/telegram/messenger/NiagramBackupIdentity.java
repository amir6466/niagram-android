package org.telegram.messenger;

/** JSON identities must represent an exact canonical signed integer, never a rounded floating number. */
public final class NiagramBackupIdentity {
    private NiagramBackupIdentity(){}
    public static long longValue(Object value){
        if(!(value instanceof Number)&&!(value instanceof String))throw new IllegalArgumentException("Invalid integer identity");
        String text=value.toString();
        if(text.length()==0||text.length()>20)throw new IllegalArgumentException("Invalid integer length");
        long result=Long.parseLong(text);
        if(!Long.toString(result).equals(text))throw new IllegalArgumentException("Noncanonical integer identity");
        return result;
    }
    public static int intValue(Object value){return Math.toIntExact(longValue(value));}
}
