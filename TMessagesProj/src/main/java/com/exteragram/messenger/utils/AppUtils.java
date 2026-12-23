package com.exteragram.messenger.utils;
import java.io.*;
public final class AppUtils {
 public static void log(String message){org.telegram.messenger.FileLog.d("NiagramPlugin: "+message);}
 public static void log(Throwable throwable){org.telegram.messenger.FileLog.e(throwable);}
 public static void log(String message,Throwable throwable){org.telegram.messenger.FileLog.e("NiagramPlugin: "+message,throwable);}
 public static String stackTraceToString(Throwable t){if(t==null)return "";StringWriter w=new StringWriter();t.printStackTrace(new PrintWriter(w));return w.toString();}
 public static int compareVersionValues(String a,String b){String[] x=a.split("\\."),y=b.split("\\.");for(int i=0;i<Math.max(x.length,y.length);i++){int l=i<x.length?Integer.parseInt(x[i]):0,r=i<y.length?Integer.parseInt(y[i]):0;if(l!=r)return Integer.compare(l,r);}return 0;}
 private static boolean compare(String op,int c){switch(op){case "<":return c<0;case ">":return c>0;case "<=":return c<=0;case ">=":return c>=0;case "==":return c==0;default:return false;}}
 public static boolean compareVersions(String op,String a,String b){return compare(op,compareVersionValues(a,b));}
 public static boolean compareVersions(String op,int a,int b){return compare(op,Integer.compare(a,b));}
 private AppUtils(){}
}
