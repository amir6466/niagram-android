package org.telegram.messenger;
/** Local display choice only. A heuristic match is not evidence that a peer blocked the account. */
public final class NiagramXfGeneralDisplayPolicy {
 private NiagramXfGeneralDisplayPolicy(){}
 public static int provider(int choice,int nativeProvider,boolean secret){if(secret)return nativeProvider;switch(choice){case 0:return 2;case 1:return 1;case 2:return 4;case 3:return -1;default:return nativeProvider;}}
 public static boolean sparseUser(long id,boolean deleted,boolean hasStatus,boolean hasPhoto,boolean minPhoto,boolean storiesUnavailable){return id!=0&&!deleted&&!hasStatus&&!hasPhoto&&!minPhoto&&!storiesUnavailable;}
}
