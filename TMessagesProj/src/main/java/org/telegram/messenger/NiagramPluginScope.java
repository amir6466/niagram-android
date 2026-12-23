package org.telegram.messenger;
public final class NiagramPluginScope {
 private static volatile int account=-1,login;private static volatile long owner;
 public static boolean ui(){int a=UserConfig.selectedAccount;UserConfig u=UserConfig.getInstance(a);return u.isClientActivated()&&u.getClientUserId()>0&&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&!NiagramConfig.accountOff(a)&&NiagramRestrictedAccess.fullUi();}
 public static synchronized boolean bind(){if(!ui())return false;account=UserConfig.selectedAccount;UserConfig u=UserConfig.getInstance(account);owner=u.getClientUserId();login=u.loginTime;return true;}
 public static boolean live(){int a=account;if(a<0||a!=UserConfig.selectedAccount||!ui())return false;UserConfig u=UserConfig.getInstance(a);return u.getClientUserId()==owner&&u.loginTime==login;}
 public static boolean matches(int value){return value==account&&live();}
 public static void retire(){account=-1;owner=0;}
 public static final class Lease {
  private final int boundAccount=UserConfig.selectedAccount;
  private final long uid=UserConfig.getInstance(boundAccount).getClientUserId();
  private final int epoch=UserConfig.getInstance(boundAccount).loginTime;
  private boolean closed;
  public boolean live(){UserConfig u=UserConfig.getInstance(boundAccount);return !closed&&boundAccount==UserConfig.selectedAccount&&ui()&&u.getClientUserId()==uid&&u.loginTime==epoch;}
  public void close(){closed=true;}
 }
 private NiagramPluginScope(){}
}
