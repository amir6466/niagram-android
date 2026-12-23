package org.telegram.messenger;
public final class NiagramPluginQueue {
 public static volatile DispatchQueue queue;
 public static synchronized DispatchQueue ensure(){if(queue==null||!queue.isAlive()){queue=new DispatchQueue("NiagramPlugins");try{Utilities.class.getField("pluginsQueue").set(null,queue);}catch(ReflectiveOperationException e){queue.recycle();queue=null;throw new IllegalStateException("Niagram plugin Utilities queue bridge is missing",e);}}return queue;}
 private NiagramPluginQueue(){}
}
