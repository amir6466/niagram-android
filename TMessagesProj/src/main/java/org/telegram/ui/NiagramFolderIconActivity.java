package org.telegram.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Components.*;
import java.io.*;
import java.util.*;

/** Original seven-column icon chooser, with the platform's scoped image picker. */
public final class NiagramFolderIconActivity extends BaseFragment {
    private static final int PICK=19356;
    private final java.util.function.Consumer<String> chosen;
    private final ArrayList<String> names=new ArrayList<>();
    private final HashSet<String> deleting=new HashSet<>();
    private final ArrayList<File> staged=new ArrayList<>();
    private String selected;
    private long owner,generation;
    private int login;
    private boolean waiting;
    private Adapter adapter;
    private ActionBarMenuItem remove;
    public NiagramFolderIconActivity(int account,String current,java.util.function.Consumer<String> chosen){
        setCurrentAccount(account);selected=current==null?"":current;this.chosen=chosen;
    }
    private boolean owns(){return !isFinished&&getParentActivity()!=null&&!SharedConfig.appLocked&&getUserConfig().isClientActivated()
        &&getUserConfig().getClientUserId()==owner&&getUserConfig().loginTime==login&&!NiagramConfig.accountOff(currentAccount);}
    private void reload(){names.clear();names.add("");Collections.addAll(names,NiagramFolderIcons.BUILTINS);names.addAll(NiagramFolderIcons.extras());if(adapter!=null)adapter.notifyDataSetChanged();}
    @Override public boolean onFragmentCreate(){owner=getUserConfig().getClientUserId();login=getUserConfig().loginTime;reload();return super.onFragmentCreate();}
    @Override public View createView(Context context){
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);actionBar.setTitle(LocaleController.getString(R.string.BiftorTabIcon));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){
            if(id==-1){if(!deleting.isEmpty()){deleting.clear();adapter.notifyDataSetChanged();remove.setVisibility(View.GONE);}else finishFragment();}
            else if(id==1&&owns()){chosen.accept(selected);finishFragment();}
            else if(id==2)pick();else if(id==3)deleteSelected();else if(id==4&&owns()){deleting.clear();deleting.addAll(NiagramFolderIcons.extras());remove.setVisibility(deleting.isEmpty()?View.GONE:View.VISIBLE);adapter.notifyDataSetChanged();}
        }});
        ActionBarMenu menu=actionBar.createMenu();menu.addItem(1,LocaleController.getString(R.string.Save).toUpperCase());menu.addItem(2,R.drawable.msg_add);
        remove=menu.addItem(3,R.drawable.msg_delete);remove.setVisibility(View.GONE);menu.addItem(4,R.drawable.msg_select);
        FrameLayout root=new FrameLayout(context);fragmentView=root;root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        RecyclerListView grid=new RecyclerListView(context);grid.setLayoutManager(new GridLayoutManager(context,7));grid.setAdapter(adapter=new Adapter());root.addView(grid,LayoutHelper.createFrame(-1,-1));
        grid.setOnItemClickListener((v,index)->{if(!owns()||index<0||index>=names.size())return;String name=names.get(index);
            if(deleting.isEmpty())selected=name;else toggle(name);adapter.notifyDataSetChanged();});
        grid.setOnItemLongClickListener((v,index)->{if(owns()&&index>=0&&index<names.size()){toggle(names.get(index));adapter.notifyDataSetChanged();}return true;});
        return fragmentView;
    }
    private void toggle(String name){if(name.isEmpty()||NiagramFolderIcons.resource(name)!=0)return;if(!deleting.remove(name))deleting.add(name);remove.setVisibility(deleting.isEmpty()?View.GONE:View.VISIBLE);}
    private void deleteSelected(){
        if(!owns()||deleting.isEmpty())return;ArrayList<String> snapshot=new ArrayList<>(deleting);
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(R.string.BiftorTabIcon))
            .setMessage(String.format(LocaleController.getString(R.string.BiftorRemoveExtraIconWarning),snapshot.size()))
            .setPositiveButton(LocaleController.getString(R.string.Delete),(d,w)->{
                if(!owns())return;ArrayList<String> keep=NiagramFolderIcons.extras();
                for(String name:snapshot){try{File file=NiagramFolderIcons.file(NiagramFolderIcons.directory(),name);if(!file.exists()||file.delete()){keep.remove(name);if(name.equals(selected))selected="";}}catch(Exception e){FileLog.e(e);}}
                NiagramFolderIcons.saveExtras(keep);deleting.clear();remove.setVisibility(View.GONE);reload();getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUpdated);
            }).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create());
    }
    private void pick(){if(!owns()||waiting)return;waiting=true;Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        try{startActivityForResult(intent,PICK);}catch(Exception e){waiting=false;FileLog.e(e);}}
    @Override public void onActivityResultFragment(int request,int result,Intent data){
        if(request!=PICK){super.onActivityResultFragment(request,result,data);return;}if(!waiting)return;waiting=false;
        if(result!=Activity.RESULT_OK||data==null||!owns())return;
        ArrayList<Uri> uris=new ArrayList<>();if(data.getClipData()!=null){int n=Math.min(32,data.getClipData().getItemCount());for(int i=0;i<n;i++)uris.add(data.getClipData().getItemAt(i).getUri());}else if(data.getData()!=null)uris.add(data.getData());
        if(uris.isEmpty())return;final long token=++generation;
        CharSequence[] sizes={"24","36","48","72","96","128","192","Auto","Stock"};
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(LocaleController.getString(R.string.BiftorTabIconSize)).setItems(sizes,(d,which)->{
            if(!owns()||token!=generation)return;int target=which<7?Integer.parseInt(sizes[which].toString()):which==7?AndroidUtilities.dp(40):0;
            Context context=getParentActivity().getApplicationContext();Utilities.globalQueue.postRunnable(()->importIcons(context,uris,target,token));
        }).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create());
    }
    private void importIcons(Context context,ArrayList<Uri> uris,int target,long token){
        ArrayList<File> ready=new ArrayList<>();
        for(Uri uri:uris){File temporary=null;Bitmap bitmap=null,scaled=null;
            try{
                temporary=File.createTempFile("niagram-icon-import-",".tmp",context.getCacheDir());
                try(InputStream in=context.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temporary)){
                    if(in==null)throw new IOException("Image unavailable");byte[] bytes=new byte[16384];long count=0;int n;
                    while((n=in.read(bytes))!=-1){if(n>8L*1024*1024-count)throw new IOException("Icon too large");out.write(bytes,0,n);count+=n;}}
                BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(temporary.toString(),bounds);
                if(bounds.outWidth<=0||bounds.outHeight<=0||bounds.outWidth>16384||bounds.outHeight>16384)throw new IOException("Invalid image bounds");
                bounds.inSampleSize=1;int limit=target>0?Math.max(target*2,256):2048;
                while(bounds.outWidth/bounds.inSampleSize>limit||bounds.outHeight/bounds.inSampleSize>limit)bounds.inSampleSize*=2;
                bounds.inJustDecodeBounds=false;bitmap=BitmapFactory.decodeFile(temporary.toString(),bounds);if(bitmap==null)throw new IOException("Image unavailable");
                scaled=target>0?Bitmap.createScaledBitmap(bitmap,target,target,true):bitmap;
                try(OutputStream out=new FileOutputStream(temporary)){if(!scaled.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("Image unavailable");}
                if(temporary.length()>8L*1024*1024)throw new IOException("Icon too large");ready.add(temporary);temporary=null;
            }catch(Exception e){FileLog.e(e);}finally{if(temporary!=null)temporary.delete();if(scaled!=null&&scaled!=bitmap)scaled.recycle();if(bitmap!=null)bitmap.recycle();}
        }
        AndroidUtilities.runOnUIThread(()->{
            if(!owns()||generation!=token){for(File file:ready)file.delete();return;}
            ArrayList<String> extras=NiagramFolderIcons.extras();File directory=NiagramFolderIcons.directory();
            try{if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Icon library unavailable");
                for(File file:ready){if(extras.size()>=128){file.delete();continue;}String name="niagram-icon-"+UUID.randomUUID()+".png";
                    File destination=NiagramFolderIcons.file(directory,name);if(file.renameTo(destination))extras.add(name);else file.delete();}
                NiagramFolderIcons.saveExtras(extras);reload();
            }catch(Exception e){FileLog.e(e);for(File file:ready)file.delete();}
        });
    }
    @Override public void onFragmentDestroy(){generation++;waiting=false;super.onFragmentDestroy();}
    private final class Adapter extends RecyclerListView.SelectionAdapter{
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder){return true;}
        @Override public int getItemCount(){return names.size();}
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent,int type){
            FrameLayout cell=new FrameLayout(parent.getContext());cell.setLayoutParams(new RecyclerView.LayoutParams(-1,AndroidUtilities.dp(52)));
            ImageView icon=new ImageView(parent.getContext());icon.setScaleType(ImageView.ScaleType.FIT_CENTER);cell.addView(icon,LayoutHelper.createFrame(36,36,Gravity.CENTER));
            GroupCreateCheckBox check=new GroupCreateCheckBox(parent.getContext());check.setCheckScale(.9f);cell.addView(check,LayoutHelper.createFrame(18,18,Gravity.RIGHT|Gravity.BOTTOM,0,0,2,2));
            return new RecyclerListView.Holder(cell);
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder,int position){
            FrameLayout cell=(FrameLayout)holder.itemView;ImageView icon=(ImageView)cell.getChildAt(0);String name=names.get(position);
            if(name.isEmpty())icon.setImageResource(R.drawable.msg_clear);else icon.setImageDrawable(NiagramFolderIcons.load(cell.getContext(),name));
            icon.setColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText),PorterDuff.Mode.SRC_IN);
            ((GroupCreateCheckBox)cell.getChildAt(1)).setChecked(deleting.isEmpty()?name.equals(selected):deleting.contains(name),false);
            cell.setContentDescription(name.isEmpty()?LocaleController.getString(R.string.Default):name);
        }
    }
}
