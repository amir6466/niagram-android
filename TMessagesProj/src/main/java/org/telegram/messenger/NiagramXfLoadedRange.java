package org.telegram.messenger;
import java.util.*;

/** Plans only already-loaded IDs. Native addToSelectedMessages still owns all counts and the100-message cap. */
public final class NiagramXfLoadedRange {
    private NiagramXfLoadedRange(){}
    public static ArrayList<Integer> plan(List<Integer> loaded,Set<Integer> selected,int first,int last){
        ArrayList<Integer> result=new ArrayList<>();if(loaded==null||selected==null||first<=0||last<=0||selected.size()>=100)return result;
        int low=Math.min(first,last),high=Math.max(first,last),room=100-selected.size();HashSet<Integer> seen=new HashSet<>(selected);
        for(Integer id:loaded){if(id==null||id<low||id>high||!seen.add(id))continue;result.add(id);if(result.size()==room)break;}
        return result;
    }
}
