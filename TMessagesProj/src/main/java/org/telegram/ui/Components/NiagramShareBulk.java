package org.telegram.ui.Components;
import java.util.ArrayList;
import java.util.Collection;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Plans recipient selection only. Every change still runs ShareAlert's native selection callback. */
public final class NiagramShareBulk {
    private NiagramShareBulk() {}
    public static <T> boolean allSelected(Collection<T> items,Predicate<T> selected) {
        if(items==null || items.isEmpty())return false;
        for(T item:new ArrayList<>(items))if(!selected.test(item))return false;
        return true;
    }
    public static <T> void toggle(Collection<T> items,BooleanSupplier owned,Predicate<T> selected,Consumer<T> nativeToggle) {
        if(items==null || owned==null || !owned.getAsBoolean())return;
        ArrayList<T> snapshot=new ArrayList<>(items);
        boolean target=!allSelected(snapshot,selected);
        for(T item:snapshot){
            if(!owned.getAsBoolean())return;
            if(selected.test(item)!=target)nativeToggle.accept(item);
        }
    }
}
