#include "niagram_ssr_validation.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
static unsigned long checks;
#define CHECK(value) do{checks++;if(!(value)){fprintf(stderr,"validation contract failed line %d after %lu checks\n",__LINE__,checks);exit(1);}}while(0)
int main(void){
    char parameter[2200],key[300],host[300];size_t length;struct niagram_ssr_bytes bytes;
    memset(key,'x',sizeof(key));memset(host,'a',sizeof(host));CHECK(!niagram_ssr_valid_host(NULL));CHECK(!niagram_ssr_valid_protocol_param(NULL,""));CHECK(!niagram_ssr_valid_protocol_param("origin",NULL));CHECK(!niagram_ssr_valid_obfs_param("plain",NULL,"remote.test"));
    for(length=0;length<=2048;length++){
        memset(parameter,'x',length);parameter[length]=0;bytes.data=(const uint8_t*)parameter;bytes.length=length;
        CHECK(niagram_ssr_valid_text(bytes,64,true)==(length<=64));
        CHECK(niagram_ssr_valid_text(bytes,255,false)==(length>0&&length<=255));
        CHECK(niagram_ssr_valid_protocol_param("origin",parameter)==(length==0));
    }
    CHECK(niagram_ssr_valid_protocol_param("auth_chain_a","4294967295:secret"));CHECK(!niagram_ssr_valid_protocol_param("auth_chain_a","4294967296:secret"));CHECK(!niagram_ssr_valid_protocol_param("auth_chain_a","9999999999999999:secret"));CHECK(!niagram_ssr_valid_protocol_param("auth_aes128_md5","uid:secret"));
    for(length=0;length<256;length++){memcpy(parameter,"123:",4);memcpy(parameter+4,key,length);parameter[4+length]=0;CHECK(niagram_ssr_valid_protocol_param("auth_chain_f",parameter)==(length>0&&length<=127));}
    CHECK(!niagram_ssr_valid_protocol_param("auth_chain_f","#0"));CHECK(niagram_ssr_valid_protocol_param("auth_chain_f","#86400"));
    for(length=0;length<290;length++){host[length]=0;CHECK(niagram_ssr_valid_host(host)==(length>0&&length<=253));CHECK(niagram_ssr_valid_obfs_param("http_simple",host,"fallback.test")==((length==0)||(length<=253)));host[length]='a';}
    CHECK(niagram_ssr_valid_obfs_param("plain","","fallback.test"));CHECK(!niagram_ssr_valid_obfs_param("plain","ignored","fallback.test"));CHECK(niagram_ssr_valid_obfs_param("http_simple","site.test#X-Test: value\\n","fallback.test"));CHECK(!niagram_ssr_valid_obfs_param("tls1.2_ticket_auth","site.test#not-a-host","fallback.test"));
    for(length=1;length<=129;length++){size_t i,used=0;for(i=0;i<length;i++){if(i)parameter[used++]=',';memcpy(parameter+used,"a.test",6);used+=6;}parameter[used]=0;CHECK(niagram_ssr_valid_obfs_param("tls1.2_ticket_auth",parameter,"fallback.test")== (length<=64));}
    bytes.data=(const uint8_t*)"x\ny";bytes.length=3;CHECK(!niagram_ssr_valid_text(bytes,64,true));bytes.data=NULL;bytes.length=1;CHECK(!niagram_ssr_valid_text(bytes,64,true));
    printf("PASS %lu actual production parameter-bound contracts; no crypto/backend/sockets\n",checks);return 0;
}
