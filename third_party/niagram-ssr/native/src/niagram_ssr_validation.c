#include "niagram_ssr_validation.h"
#include <stdlib.h>
#include <string.h>

bool niagram_ssr_valid_text(struct niagram_ssr_bytes value,size_t maximum,bool empty){size_t i;if(value.length>maximum||(!empty&&value.length==0)||(!value.data&&value.length))return false;for(i=0;i<value.length;i++)if(value.data[i]==0||value.data[i]<32||value.data[i]==127)return false;return true;}
bool niagram_ssr_valid_host(const char *value){size_t i,length;if(!value)return false;length=strlen(value);if(!length||length>253)return false;for(i=0;i<length;i++){char c=value[i];if(!((c>='a'&&c<='z')||(c>='A'&&c<='Z')||(c>='0'&&c<='9')||c=='.'||c=='-'||c==':'))return false;}return true;}
bool niagram_ssr_valid_protocol_param(const char *protocol,const char *param){
    const char *colon,*i;uint64_t uid=0;size_t length;if(!protocol||!param)return false;length=strlen(param);
    if(!length)return true;
    if(strcmp(protocol,"auth_chain_f")==0&&param[0]=='#'){if(length<2||length>19)return false;for(i=param+1;*i;i++)if(*i<'0'||*i>'9')return false;return strtoull(param+1,NULL,10)>0;}
    if(strncmp(protocol,"auth_chain_",11)!=0&&strcmp(protocol,"auth_aes128_md5")!=0&&strcmp(protocol,"auth_aes128_sha1")!=0)return false;
    colon=strchr(param,':');if(!colon||colon==param||(size_t)(colon-param)>10||strlen(colon+1)==0||strlen(colon+1)>127)return false;
    for(i=param;i<colon;i++){if(*i<'0'||*i>'9')return false;uid=uid*10+(unsigned)(*i-'0');if(uid>UINT32_MAX)return false;}return true;
}
bool niagram_ssr_valid_obfs_param(const char *obfs,const char *param,const char *remote){
    const char *value,*start,*at;size_t count=1;if(!obfs||!param||!remote)return false;value=param[0]?param:remote;start=at=value;
    if(strcmp(obfs,"plain")==0)return !param[0];
    for(;;at++){
        if(*at==','||*at=='#'||!*at){size_t length=(size_t)(at-start);if(!length||length>253)return false;if(*at=='#')return strncmp(obfs,"http_",5)==0;if(!*at)return true;if(++count>64)return false;start=at+1;}
        if((unsigned char)*at<=32||(unsigned char)*at>=127)return false;
    }
}
