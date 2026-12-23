/* No-argument mode is offline. Explicit --loopback runs only a synthetic local
 * worker for at most thirty seconds; never packaged in the application.
 * Include the actual owned API to test its private configure gate without exporting
 * test-only entry points from the application library. */
#include "../src/niagram_ssr_api.c"
#include "encrypt.h"
#include "ssrbuffer.h"
#include "ppbloom.h"
#include <stdio.h>
#include <unistd.h>
#include <poll.h>

static unsigned checks;
static const char *method;
#define CHECK(value) do { ++checks; if (!(value)) { \
    fprintf(stderr,"FAIL method=%s line=%d check=%u\n",method?method:"config",__LINE__,checks); return 1; \
} } while(0)

static struct niagram_ssr_bytes bytes(const char *value){
    struct niagram_ssr_bytes out={(const uint8_t*)value,strlen(value)}; return out;
}
static void receiver_filter(void){
    /* Send and receive are separate machines in SS. Reset only this test's
     * process-global salt filter before simulating the independent receiver. */
    ppbloom_free(); ppbloom_init(10000,0.000001);
}
static int test_config(const char *cipher){
    struct niagram_ssr_options options={0};
    struct server_config *config;
    options.host=bytes("127.0.0.1"); options.password=bytes("niagram-077-synthetic-only");
    options.method=bytes(cipher); options.protocol=bytes("origin"); options.protocol_param=bytes("");
    options.obfs=bytes("plain"); options.obfs_param=bytes("");
    options.local_username=bytes("niagram-fixture"); options.local_password=bytes("niagram-077-local");
    options.remote_port=443; options.local_port=19089;
    CHECK(niagram_ssr_cipher_available(cipher));
    config=configure(&options); CHECK(config!=NULL);
    CHECK(strcmp(config->method,cipher)==0 && !config->udp && !config->over_tls_enable);
    release_config(config);
    options.protocol=bytes("auth_sha1_v4"); CHECK(configure(&options)==NULL);
    options.protocol=bytes("origin"); options.obfs=bytes("http_simple"); CHECK(configure(&options)==NULL);
    options.obfs=bytes("plain"); options.protocol_param=bytes("unexpected"); CHECK(configure(&options)==NULL);
    options.protocol_param=bytes(""); options.obfs_param=bytes("unexpected"); CHECK(configure(&options)==NULL);
    return 0;
}
static int test_packet(const char *cipher,size_t size){
    size_t i;
    uint8_t *data=(uint8_t*)malloc(size);
    struct cipher_env_t *env;
    struct buffer_t *packet,*good,*bad,*replay;
    for(i=0;i<size;i++)data[i]=(uint8_t)(i*37U+11U);
    env=cipher_env_new_instance("offline-contract-password",cipher);
    CHECK(env!=NULL && cipher_env_enc_method(env)==ss_cipher_type_of_name(cipher));
    packet=buffer_create_from(data,size);
    CHECK(ss_encrypt_all(env,packet,size+256)==0);
    CHECK(buffer_get_length(packet)==size+(strcmp(cipher,"aes-128-gcm")==0?16:strcmp(cipher,"aes-192-gcm")==0?24:32)+16);
    good=buffer_clone(packet); bad=buffer_clone(packet); replay=buffer_clone(packet);
    ((uint8_t*)buffer_get_data(bad))[buffer_get_length(bad)-1]^=0x80;
    receiver_filter();
    CHECK(ss_decrypt_all(env,bad,size+256)!=0);
    CHECK(ss_decrypt_all(env,good,size+256)==0);
    CHECK(buffer_get_length(good)==size && memcmp(buffer_get_data(good),data,size)==0);
    CHECK(ss_decrypt_all(env,replay,size+256)!=0);
    buffer_release(packet); buffer_release(good); buffer_release(bad); buffer_release(replay);
    cipher_env_release(env); free(data); return 0;
}
static int test_stream(const char *cipher,size_t size,size_t fragment){
    size_t i,position=0,received=0;
    uint8_t *data=(uint8_t*)malloc(size),*output=(uint8_t*)calloc(size+128,1);
    struct cipher_env_t *env=cipher_env_new_instance("offline-contract-password",cipher);
    struct enc_ctx *encoder=enc_ctx_new_instance(env,true),*decoder=enc_ctx_new_instance(env,false);
    struct buffer_t *wire;
    for(i=0;i<size;i++)data[i]=(uint8_t)(i*53U+17U);
    wire=buffer_create(size+512);
    while(position<size){
        size_t n=size-position;
        struct buffer_t *part;
        if(n>16383)n=16383;
        part=buffer_create_from(data+position,n);
        CHECK(ss_encrypt(env,part,encoder,size+512)==0);
        buffer_concatenate(wire,part); buffer_release(part); position+=n;
    }
    position=0;
    CHECK(buffer_get_length(wire)>size);
    receiver_filter();
    while(position<buffer_get_length(wire)){
        size_t n=buffer_get_length(wire)-position;
        struct buffer_t *part;
        if(n>fragment)n=fragment;
        part=buffer_create_from(buffer_get_data(wire)+position,n);
        CHECK(ss_decrypt(env,part,decoder,size+512)==0);
        CHECK(received+buffer_get_length(part)<=size);
        memcpy(output+received,buffer_get_data(part),buffer_get_length(part));
        received+=buffer_get_length(part); position+=n; buffer_release(part);
    }
    CHECK(received==size && memcmp(output,data,size)==0);
    enc_ctx_release_instance(env,encoder); enc_ctx_release_instance(env,decoder);
    buffer_release(wire); cipher_env_release(env); free(data); free(output); return 0;
}
static int loopback(const char *cipher,const char *remote_text,const char *local_text){
    struct niagram_ssr_options options={0}; struct niagram_ssr_snapshot state;
    char *end; unsigned long remote,local; uint64_t session; int error;
    remote=strtoul(remote_text,&end,10); CHECK(end!=remote_text && *end==0 && remote>=1024 && remote<=65535);
    local=strtoul(local_text,&end,10); CHECK(end!=local_text && *end==0 && local>=1024 && local<=65535 && local!=remote);
    CHECK(niagram_ss_aead_method(cipher));
    options.host=bytes("127.0.0.1"); options.password=bytes("niagram-077-synthetic-only");
    options.method=bytes(cipher); options.protocol=bytes("origin"); options.protocol_param=bytes("");
    options.obfs=bytes("plain"); options.obfs_param=bytes("");
    options.local_username=bytes("niagram-fixture"); options.local_password=bytes("niagram-077-local");
    options.remote_port=(uint16_t)remote; options.local_port=(uint16_t)local;
    session=niagram_ssr_start(&options); CHECK(session!=0);
    error=niagram_ssr_await_ready(session,10000,&state);
    CHECK(error==0 && state.status==NIAGRAM_SSR_LISTENING && state.port==local);
    printf("{\"event\":\"ready\",\"method\":\"%s\",\"local_port\":%u,\"lifetime_seconds\":30}\n",cipher,state.port); fflush(stdout);
    { unsigned tick; for(tick=0;tick<300;tick++){
        struct pollfd input={STDIN_FILENO,POLLIN,0};
        int ready=poll(&input,1,100);
        if(ready>0 && (input.revents&POLLIN)){
            char command[32]; ssize_t n=read(STDIN_FILENO,command,sizeof(command));
            if(n>=4 && memcmp(command,"STOP",4)==0)break;
        } else if(ready>0){usleep(100000);}
    }}
    error=niagram_ssr_stop_and_await(session,15000,&state);
    CHECK(error==0 && state.status==NIAGRAM_SSR_STOPPED && state.clean && state.joined);
    printf("{\"event\":\"stopped\",\"clean\":true,\"joined\":true}\n"); return 0;
}
int main(int argc,char **argv){
    const char *const methods[]={"aes-128-gcm","aes-192-gcm","aes-256-gcm","chacha20-ietf-poly1305","xchacha20-ietf-poly1305"};
    const size_t sizes[]={1,32,1024,16383};
    size_t i,j;
    if(argc==5 && strcmp(argv[1],"--loopback")==0){method=argv[2];return loopback(argv[2],argv[3],argv[4]);}
    if(argc!=1){fprintf(stderr,"Usage: contract [--loopback METHOD REMOTE_LOOPBACK_PORT LOCAL_SOCKS_PORT]\n");return 2;}
    CHECK(!niagram_ssr_cipher_available(NULL)); CHECK(!niagram_ssr_cipher_available("unknown-gcm"));
    for(i=0;i<sizeof(methods)/sizeof(methods[0]);i++){
        method=methods[i]; if(test_config(method))return 1;
        for(j=0;j<sizeof(sizes)/sizeof(sizes[0]);j++)if(test_packet(method,sizes[j]))return 1;
        if(test_stream(method,40000,997)||test_stream(method,128,1))return 1;
        printf("PASS %s packet/authentication/replay/tcp-fragments/config\n",method);
    }
    printf("PASS five-AEAD offline native contract checks=%u network=never JNI-signatures=unchanged\n",checks);
    return 0;
}
