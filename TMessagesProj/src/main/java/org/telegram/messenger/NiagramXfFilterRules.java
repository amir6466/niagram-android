package org.telegram.messenger;

import java.util.*;
import java.util.regex.*;

/** Pure local matching. Character/time budgets bound user-supplied regular expressions. */
public final class NiagramXfFilterRules {
    public static final int MAX_PATTERN=512,MAX_RULES=256,MAX_TEXT=32768,MAX_RANGES=256;
    private NiagramXfFilterRules(){}
    public static final class Rule {
        public final String id,regex;public final Long dialog;public final boolean enabled,caseInsensitive,reversed;private final Pattern pattern;
        public Rule(String id,String regex,Long dialog,boolean enabled,boolean caseInsensitive,boolean reversed){
            if(regex==null||regex.isEmpty()||regex.length()>MAX_PATTERN||id!=null&&id.length()>128)throw new IllegalArgumentException("Invalid filter length");
            int depth=0,max=0;boolean escaped=false,bracket=false;for(char c:regex.toCharArray()){if(escaped){escaped=false;continue;}if(c=='\\'){escaped=true;continue;}if(c=='[')bracket=true;if(c==']')bracket=false;if(!bracket&&c=='(')max=Math.max(max,++depth);if(!bracket&&c==')')depth--;}
            if(max>32)throw new IllegalArgumentException("Filter nesting is too deep");
            Pattern compiled;try{compiled=Pattern.compile(regex,Pattern.MULTILINE|(caseInsensitive?Pattern.CASE_INSENSITIVE:0));}catch(PatternSyntaxException|StackOverflowError invalid){throw new IllegalArgumentException("Invalid regular expression");}
            this.id=id==null||id.isEmpty()?UUID.randomUUID().toString():id;this.regex=regex;this.dialog=dialog;this.enabled=enabled;this.caseInsensitive=caseInsensitive;this.reversed=reversed;pattern=compiled;
        }
    }
    public static final class Result {
        public final boolean matched,budgetExceeded;public final List<int[]> ranges;
        private Result(boolean matched,boolean exceeded,List<int[]> ranges){this.matched=matched;budgetExceeded=exceeded;this.ranges=Collections.unmodifiableList(ranges);}
    }
    private static final class Budget {int operations=200000;long deadline=System.nanoTime()+15000000L;void use(){if(--operations<0||(operations&255)==0&&System.nanoTime()>deadline)throw new Exhausted();}}
    private static final class Exhausted extends RuntimeException {}
    private static final class Bounded implements CharSequence {
        final String text;final int start,end;final Budget budget;Bounded(String text,Budget budget){this(text,0,text.length(),budget);}Bounded(String text,int start,int end,Budget budget){this.text=text;this.start=start;this.end=end;this.budget=budget;}
        public int length(){return end-start;}public char charAt(int index){budget.use();if(index<0||index>=length())throw new IndexOutOfBoundsException();return text.charAt(start+index);}public CharSequence subSequence(int from,int to){if(from<0||to<from||to>length())throw new IndexOutOfBoundsException();return new Bounded(text,start+from,start+to,budget);}public String toString(){return text.substring(start,end);}
    }
    public static Result evaluate(String text,long dialog,List<Rule> rules,boolean sharedInPrivate,boolean mask,boolean matchedOnly,Set<String> excluded){
        if(text==null||text.isEmpty()||text.length()>MAX_TEXT)return new Result(false,false,new ArrayList<>());
        boolean hit=false;ArrayList<int[]> ranges=new ArrayList<>();Budget budget=new Budget();int tested=0;
        try{for(Rule rule:rules){if(++tested>MAX_RULES)break;if(!rule.enabled||rule.dialog!=null&&rule.dialog!=dialog||rule.dialog==null&&(dialog>0&&!sharedInPrivate||excluded!=null&&excluded.contains(rule.id))||mask&&rule.reversed)continue;
            Matcher matcher=rule.pattern.matcher(new Bounded(text,budget));boolean found=matcher.find();boolean applies=rule.reversed?!found:found;if(!applies)continue;hit=true;
            if(mask&&matchedOnly&&!rule.reversed){do{int start=matcher.start(),end=matcher.end();if(end>start){ranges.add(new int[]{start,end});if(ranges.size()>=MAX_RANGES)break;}}while(matcher.find());}
            if(!mask||!matchedOnly)break;
        }}catch(Exhausted|StackOverflowError exhausted){return new Result(hit,true,merge(ranges));}
        return new Result(hit,false,merge(ranges));
    }
    public static ArrayList<int[]> merge(List<int[]> input){ArrayList<int[]> sorted=new ArrayList<>();for(int[] r:input)if(r!=null&&r.length==2&&r[0]>=0&&r[1]>r[0])sorted.add(r.clone());sorted.sort((a,b)->Integer.compare(a[0],b[0]));ArrayList<int[]> output=new ArrayList<>();for(int[] r:sorted){if(output.isEmpty()||r[0]>output.get(output.size()-1)[1])output.add(r);else output.get(output.size()-1)[1]=Math.max(output.get(output.size()-1)[1],r[1]);}return output;}
    public static String redact(String text,List<int[]> ranges){StringBuilder output=new StringBuilder();int at=0;for(int[] r:merge(ranges)){if(r[1]>text.length())continue;output.append(text,at,r[0]).append("•••");at=r[1];}return output.append(text,at,text.length()).toString();}
}
