package org.telegram.messenger;
import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** One directory only. Foreign names, directories and symlinks are never followed or removed. */
public final class NiagramXfAttachmentFiles {
    private NiagramXfAttachmentFiles(){}
    public static boolean ownedName(String name){return name.matches("a_[a-f0-9]{64}\\.[A-Za-z0-9]{1,8}");}
    public static boolean partialName(String name){return name.matches("copy_[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}\\.part");}
    private static File root(File directory)throws IOException{File absolute=directory.getAbsoluteFile(),parent=absolute.getParentFile();if(parent==null)throw new IOException("Archive parent unavailable");File canonical=directory.getCanonicalFile(),expected=new File(parent.getCanonicalFile(),absolute.getName());if(!canonical.equals(expected))throw new IOException("Redirected attachment folder rejected");return canonical;}
    public static File directFile(File directory,File candidate) throws IOException {File root=root(directory),file=candidate.getCanonicalFile();return file.equals(new File(root,candidate.getName()))&&file.getParentFile().equals(root)&&file.isFile()?file:null;}
    public static long recover(File directory,Set<String> indexed,BooleanSupplier permitted) throws IOException {
        root(directory);if(!directory.exists())return 0;if(!directory.isDirectory())throw new IOException("Archive path is not a directory");File[] children=directory.listFiles();if(children==null)throw new IOException("Cannot inspect attachment archive");long removed=0;
        for(File candidate:children){if(!permitted.getAsBoolean())throw new IOException("Recovery cancelled");String name=candidate.getName();if(!ownedName(name)&&!partialName(name))continue;File file=directFile(directory,candidate);if(file==null)continue;if(ownedName(name)&&indexed.contains(file.getCanonicalPath()))continue;long size=file.length();if(!file.delete()&&file.exists())throw new IOException("Cannot remove incomplete attachment copy");removed+=size;}
        return removed;
    }
}
