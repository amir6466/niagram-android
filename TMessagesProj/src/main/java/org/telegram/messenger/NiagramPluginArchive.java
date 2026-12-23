package org.telegram.messenger;

import java.io.*;
import java.util.HashSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Bounds are applied to bytes actually inflated, including ZIP entries with unknown sizes. */
public final class NiagramPluginArchive {
 public static final long MAX_PLUGIN_BYTES=2L*1024*1024;
 public static boolean sdkModuleExists(File directory,String name){return new File(directory,name+".py").isFile()||new File(directory,name+".pyc").isFile()||new File(directory,name+".so").isFile();}
 public static void extract(InputStream input, File target) throws IOException {
  extract(input,target,128L*1024*1024,32L*1024*1024,4096);
 }
 public static void extract(InputStream input,File target,long maxTotal,long maxFile,int maxEntries) throws IOException {
  if(maxTotal<=0||maxFile<=0||maxEntries<=0)throw new IllegalArgumentException("archive bounds");
  if(!target.isDirectory()&&!target.mkdirs())throw new IOException("Cannot create SDK directory");
  String root=target.getCanonicalPath()+File.separator;
  HashSet<String> paths=new HashSet<>();long total=0;int entries=0;
  try(ZipInputStream zip=new ZipInputStream(input)){
   ZipEntry entry;byte[] buffer=new byte[8192];
   while((entry=zip.getNextEntry())!=null){
    if(++entries>maxEntries)throw new IOException("Too many SDK entries");
    String name=entry.getName();
    if(name.isEmpty()||name.indexOf('\\')>=0||name.startsWith("/")||name.indexOf(':')>=0)throw new IOException("Invalid SDK path");
    File out=new File(target,name);String canonical=out.getCanonicalPath();
    if(!canonical.startsWith(root)||!paths.add(canonical))throw new IOException("Duplicate or escaping SDK path");
    if(entry.getSize()>maxFile)throw new IOException("SDK entry exceeds limit");
    if(entry.isDirectory()){if(!out.isDirectory()&&!out.mkdirs())throw new IOException("SDK mkdir failed");}
    else {
     File parent=out.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("SDK parent mkdir failed");
     long size=0;
     try(FileOutputStream stream=new FileOutputStream(out,false)){
      int n;while((n=zip.read(buffer))!=-1){size+=n;total+=n;if(size>maxFile||total>maxTotal)throw new IOException("Inflated SDK exceeds limit");stream.write(buffer,0,n);}
     }
    }
    zip.closeEntry();
   }
  }
 }
 public static void copyPlugin(File source,File target) throws IOException {
  if(!source.isFile()||source.length()>MAX_PLUGIN_BYTES)throw new IOException("Plugin exceeds 2 MiB limit");
  try(InputStream input=new FileInputStream(source);FileOutputStream output=new FileOutputStream(target)){
   byte[] buffer=new byte[8192];long total=0;int n;
   while((n=input.read(buffer))!=-1){total+=n;if(total>MAX_PLUGIN_BYTES)throw new IOException("Plugin exceeds 2 MiB limit");output.write(buffer,0,n);}output.getFD().sync();
  }
 }
 private NiagramPluginArchive(){}
}
