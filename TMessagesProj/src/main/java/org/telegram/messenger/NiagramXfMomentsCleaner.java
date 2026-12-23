package org.telegram.messenger;
import java.util.function.BooleanSupplier;

/** One explicit owner-bound cleanup. The canonical deleted archive keeps its existing separate action. */
public final class NiagramXfMomentsCleaner {
    public static final String PREFIX="ayuspy_clear_toggled_";
    private NiagramXfMomentsCleaner(){}
    public static final class Plan {public final boolean attachments,history,cache;public Plan(boolean attachments,boolean history,boolean cache){this.attachments=attachments;this.history=history;this.cache=cache;}public boolean any(){return attachments||history||cache;}}
    public static final class Result {public boolean attachments,history,cache;public String cacheRefusal;public final Plan plan;Result(Plan plan){this.plan=plan;}}
    public static boolean selected(int index){if(index<0||index>2)throw new IllegalArgumentException();return MessagesController.getGlobalMainSettings().getBoolean(PREFIX+index,false);}
    public static void select(int index,boolean value){if(index<0||index>2)throw new IllegalArgumentException();MessagesController.getGlobalMainSettings().edit().putBoolean(PREFIX+index,value).apply();}
    public static void run(NiagramXfMoments.Owner owner,Plan plan,BooleanSupplier current,Utilities.Callback<Result> callback){if(owner==null||plan==null||!plan.any()||!owner.live()||!current.getAsBoolean())return;new Job(owner,plan,current,callback).next();}
    private static final class Job {
        final NiagramXfMoments.Owner owner;final Plan plan;final BooleanSupplier current;final Utilities.Callback<Result> callback;final Result result;int step;boolean finished;
        Job(NiagramXfMoments.Owner owner,Plan plan,BooleanSupplier current,Utilities.Callback<Result> callback){this.owner=owner;this.plan=plan;this.current=current;this.callback=callback;result=new Result(plan);}
        boolean live(){return !finished&&owner.live()&&current.getAsBoolean();}
        void next(){if(!live())return;
            if(step==0){step=1;if(plan.attachments){NiagramXfAttachments.cleanup(owner,true,ok->{if(!live()||step!=1)return;result.attachments=Boolean.TRUE.equals(ok);next();});return;}}
            if(step==1){step=2;if(plan.history){NiagramXfHistory.clear(owner,"all",ok->{if(!live()||step!=2)return;result.history=Boolean.TRUE.equals(ok);next();});return;}}
            if(step==2){step=3;if(plan.cache){MessagesStorage.getInstance(owner.account).clearLocalDatabase(this::live,ok->{if(!live()||step!=3)return;result.cache=Boolean.TRUE.equals(ok);next();},reason->{if(live()&&step==3)result.cacheRefusal=reason;});return;}}
            if(step==3){finished=true;callback.run(result);}
        }
    }
}
