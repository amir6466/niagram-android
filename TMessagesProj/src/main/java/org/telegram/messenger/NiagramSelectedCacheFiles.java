package org.telegram.messenger;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Exact regular files only. Never recursive, deferred, exported, or a whole-cache clear. */
public final class NiagramSelectedCacheFiles {
    private NiagramSelectedCacheFiles() {}
    private static boolean contained(File file,List<File> roots) throws Exception {
        String path=file.getCanonicalPath();
        for(File root:roots) {
            if(root==null||!root.isDirectory())continue;
            String parent=root.getCanonicalPath();
            if(path.startsWith(parent+File.separator))return true;
        }
        return false;
    }
    public static ArrayList<File> eligible(List<File> candidates,List<File> roots) {
        ArrayList<File> result=new ArrayList<>();HashSet<String> seen=new HashSet<>();
        if(candidates==null||roots==null||candidates.size()>10000)return result;
        for(File file:candidates) {
            try {
                if(file!=null&&file.isFile()&&contained(file,roots)&&seen.add(file.getCanonicalPath()))result.add(file);
            } catch(Exception invalid) { }
        }
        return result;
    }
    public static int deleteExact(List<File> candidates,List<File> roots,BooleanSupplier valid) {
        if(valid==null||!valid.getAsBoolean())return 0;
        int removed=0;
        for(File file:eligible(candidates,roots)) {
            if(!valid.getAsBoolean())break;
            try {
                // Revalidate containment immediately before deleting the selected
                // path. File.delete removes only this file/link, never a directory.
                if(file.isFile()&&contained(file,roots)&&file.delete())removed++;
            } catch(Exception invalid) { }
        }
        return removed;
    }
}
