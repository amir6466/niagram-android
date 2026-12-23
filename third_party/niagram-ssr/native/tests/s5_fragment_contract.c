#include "s5.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
static unsigned long checks;
#define CHECK(value) do{checks++;if(!(value)){fprintf(stderr,"contract failed at line %d after %lu checks\n",__LINE__,checks);exit(1);}}while(0)
static void packet_test(uint16_t port,size_t chunk){
    uint8_t packet[]={5,2,0,2,1,3,'u','s','r',3,'p','w','d',5,1,0,1,192,0,2,1,0,0,0xaa,0xbb};
    struct s5_ctx *parser=s5_ctx_create();size_t position=0,phase=0;bool complete=false;packet[21]=(uint8_t)(port>>8);packet[22]=(uint8_t)port;CHECK(parser!=NULL);
    while(position<sizeof(packet)&&!complete){size_t length=sizeof(packet)-position;if(length>chunk)length=chunk;uint8_t *at=packet+position;size_t remaining=length;
        while(remaining){enum s5_result result=s5_parse(parser,&at,&remaining);
            if(result==s5_result_need_more){CHECK(remaining==0);break;}
            if(phase==0){CHECK(result==s5_result_auth_select);CHECK((s5_get_auth_methods(parser)&s5_auth_passwd)!=0);CHECK(s5_select_auth(parser,s5_auth_passwd)==0);phase++;}
            else if(phase==1){CHECK(result==s5_result_auth_verify);CHECK(niagram_s5_verify_password(parser,(const uint8_t*)"usr",3,(const uint8_t*)"pwd",3));phase++;}
            else{CHECK(result==s5_result_exec_cmd);CHECK(s5_get_cmd(parser)==s5_cmd_tcp_connect);CHECK(s5_get_dport(parser)==port);CHECK(s5_get_address_type(parser)==s5_atyp_ipv4);CHECK(memcmp(s5_get_address(parser),packet+17,4)==0);CHECK((size_t)(at-packet)==23);complete=true;break;}
        }
        position=(size_t)(at-packet);if(complete)break;
    }
    CHECK(complete&&phase==2);s5_ctx_release(parser);
}
static void failure_test(const uint8_t *packet,size_t length){struct s5_ctx *parser=s5_ctx_create();uint8_t *at=(uint8_t*)packet;size_t remaining=length;enum s5_result result=s5_parse(parser,&at,&remaining);CHECK(result<0);s5_ctx_release(parser);}
static void wrong_password(void){uint8_t greeting[]={5,1,2};uint8_t auth[]={1,3,'u','s','r',3,'p','w','d'};struct s5_ctx *parser=s5_ctx_create();uint8_t *at=greeting;size_t size=sizeof(greeting);CHECK(s5_parse(parser,&at,&size)==s5_result_auth_select);CHECK(s5_select_auth(parser,s5_auth_passwd)==0);at=auth;size=sizeof(auth);CHECK(s5_parse(parser,&at,&size)==s5_result_auth_verify);CHECK(!niagram_s5_verify_password(parser,(const uint8_t*)"usr",3,(const uint8_t*)"bad",3));CHECK(!niagram_s5_verify_password(parser,(const uint8_t*)"usr",3,(const uint8_t*)"pwd",3));s5_ctx_release(parser);}
static void invalid_after_auth(void){
    uint8_t greeting[]={5,1,2},auth[]={1,1,'u',1,'p'};
    uint8_t invalid[][10]={{5,1,1,1,192,0,2,1,1,187},{5,1,0,1,192,0,2,1,0,0},{5,1,0,3,0,0,0,0,0,0},{5,1,0,9,0,0,0,0,0,0}};size_t i;
    for(i=0;i<sizeof(invalid)/sizeof(invalid[0]);i++){struct s5_ctx *parser=s5_ctx_create();uint8_t *at=greeting;size_t size=sizeof(greeting);CHECK(s5_parse(parser,&at,&size)==s5_result_auth_select);CHECK(s5_select_auth(parser,s5_auth_passwd)==0);at=auth;size=sizeof(auth);CHECK(s5_parse(parser,&at,&size)==s5_result_auth_verify);CHECK(niagram_s5_verify_password(parser,(const uint8_t*)"u",1,(const uint8_t*)"p",1));at=invalid[i];size=sizeof(invalid[i]);CHECK(s5_parse(parser,&at,&size)<0);s5_ctx_release(parser);}
    for(i=0;i<2;i++){uint8_t bad_auth[][4]={{1,0,0,0},{1,1,'u',0}};struct s5_ctx *parser=s5_ctx_create();uint8_t *at=greeting;size_t size=sizeof(greeting);CHECK(s5_parse(parser,&at,&size)==s5_result_auth_select);CHECK(s5_select_auth(parser,s5_auth_passwd)==0);at=bad_auth[i];size=sizeof(bad_auth[i]);CHECK(s5_parse(parser,&at,&size)<0);s5_ctx_release(parser);}
}
static uint8_t *allocation;static size_t requested;
static void *guard_allocate(size_t length){requested=length;allocation=malloc(length+32);CHECK(allocation!=NULL);memset(allocation,0xa5,length+32);return allocation+16;}
static void guards(void){size_t i;for(i=0;i<16;i++){CHECK(allocation[i]==0xa5);CHECK(allocation[16+requested+i]==0xa5);}free(allocation);allocation=NULL;}
static void *failed_allocate(size_t length){(void)length;return NULL;}
static struct s5_ctx *request_parser(uint8_t *request,size_t length){uint8_t greeting[]={5,1,0};struct s5_ctx *parser=s5_ctx_create();uint8_t *at=greeting;size_t size=sizeof(greeting);CHECK(parser!=NULL);CHECK(s5_parse(parser,&at,&size)==s5_result_auth_select);CHECK(s5_select_auth(parser,s5_auth_none)==0);at=request;size=length;CHECK(s5_parse(parser,&at,&size)==s5_result_exec_cmd&&size==0);return parser;}
static void packaging(void){
    size_t length,size;uint8_t request[300],*result;struct s5_ctx *parser;
    for(length=1;length<=255;length++){
        request[0]=5;request[1]=1;request[2]=0;request[3]=3;request[4]=(uint8_t)length;memset(request+5,'a',length);request[5+length]=1;request[6+length]=187;parser=request_parser(request,7+length);
        size=0;result=s5_address_package_create(parser,guard_allocate,&size);CHECK(result!=NULL&&requested==length+4&&size==length+4);CHECK(result[0]==3&&result[1]==length&&result[size-2]==1&&result[size-1]==187);CHECK(memcmp(result+2,request+5,length)==0);guards();
        size=99;CHECK(s5_address_package_create(parser,failed_allocate,&size)==NULL&&size==0);
        size=0;result=s5_connect_response_package(parser,guard_allocate,&size);CHECK(result!=NULL&&size==10&&requested==10&&result[0]==5&&result[1]==0&&result[3]==1);guards();size=99;CHECK(s5_connect_response_package(parser,failed_allocate,&size)==NULL&&size==0);s5_ctx_release(parser);
    }
    request[0]=5;request[1]=1;request[2]=0;request[3]=4;memset(request+4,0x12,16);request[20]=255;request[21]=255;parser=request_parser(request,22);result=s5_address_package_create(parser,guard_allocate,&size);CHECK(result&&requested==19&&size==19&&result[0]==4&&result[17]==255&&result[18]==255);guards();s5_ctx_release(parser);
}
int main(void){uint32_t port;size_t chunk;for(port=1;port<=65535;port++)packet_test((uint16_t)port,1);for(chunk=1;chunk<=25;chunk++)packet_test(443,chunk);{const uint8_t bad_version[]={4,1,2},zero_methods[]={5,0};failure_test(bad_version,sizeof(bad_version));failure_test(zero_methods,sizeof(zero_methods));}wrong_password();invalid_after_auth();packaging();printf("PASS %lu actual patched S5 parser/auth/fragment/packaging contracts; no sockets/backend traffic\n",checks);return 0;}
