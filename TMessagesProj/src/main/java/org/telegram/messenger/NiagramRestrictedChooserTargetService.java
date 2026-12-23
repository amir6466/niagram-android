package org.telegram.messenger;

import android.content.ComponentName;
import android.content.IntentFilter;
import android.service.chooser.ChooserTarget;
import androidx.sharetarget.ChooserTargetServiceCompat;
import java.util.Collections;
import java.util.List;

/** Legacy Android direct-share lookup is guarded in addition to shortcut publication/retraction. */
public class NiagramRestrictedChooserTargetService extends ChooserTargetServiceCompat {
    @Override public List<ChooserTarget> onGetChooserTargets(ComponentName target,IntentFilter filter) {
        ApplicationLoader.postInitApplication();
        NiagramRestrictedBackground.Lease lease=NiagramRestrictedBackground.captureFull(UserConfig.selectedAccount);
        if(lease==null)return Collections.emptyList();
        List<ChooserTarget> result=super.onGetChooserTargets(target,filter);
        return NiagramRestrictedBackground.currentFull(lease)?result:Collections.emptyList();
    }
}
