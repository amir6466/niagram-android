#include "niagram_ssr_api.h"
#include "niagram_ssr_core.h"
#include "niagram_ssr_validation.h"
#include "ssr_executive.h"
#include <mbedtls/cipher.h>
#include <mbedtls/md.h>
#include <sodium.h>
#include <pthread.h>
#include <errno.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

struct session {
    pthread_t thread;struct server_config *config;struct niagram_ssr_credentials credentials;
    struct niagram_ssr_loop_hooks hooks;uv_async_t *command;
    enum niagram_ssr_status status;int error;uint16_t port;
    bool stop_requested,finished,joined,joining,clean;
};
static pthread_mutex_t guard=PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t changed;static pthread_once_t condition_once=PTHREAD_ONCE_INIT;
static struct session *current;static bool ever_started,condition_ready;
static void initialize_condition(void){pthread_condattr_t attributes;if(pthread_condattr_init(&attributes)!=0)return;if(pthread_condattr_setclock(&attributes,CLOCK_MONOTONIC)==0&&pthread_cond_init(&changed,&attributes)==0)condition_ready=true;pthread_condattr_destroy(&attributes);}
static bool member(const char *name,const char *const *values){size_t i;if(!name)return false;for(i=0;values[i];i++)if(strcmp(name,values[i])==0)return true;return false;}
bool niagram_ssr_protocol_available(const char *name){
    static const char *const protocols[]={"origin","verify_simple","auth_simple","auth_sha1","auth_sha1_v2","auth_sha1_v4","auth_aes128_md5","auth_aes128_sha1","auth_chain_a","auth_chain_b","auth_chain_c","auth_chain_d","auth_chain_e","auth_chain_f",NULL};
    if(!member(name,protocols)||mbedtls_md_info_from_type(MBEDTLS_MD_MD5)==NULL||mbedtls_md_info_from_type(MBEDTLS_MD_SHA1)==NULL)return false;
    if(strncmp(name,"auth_chain_",11)==0&&mbedtls_cipher_info_from_string("ARC4-128")==NULL)return false;
    if(strncmp(name,"auth_aes128_",12)==0&&mbedtls_cipher_info_from_string("AES-128-CBC")==NULL)return false;
    return true;
}
bool niagram_ssr_obfs_available(const char *name){static const char *const methods[]={"plain","http_simple","http_post","http_mix","tls1.2_ticket_auth","tls1.2_ticket_fastauth",NULL};return member(name,methods);}
static bool niagram_ss_aead_method(const char *name){
    static const char *const methods[]={"aes-128-gcm","aes-192-gcm","aes-256-gcm","chacha20-ietf-poly1305","xchacha20-ietf-poly1305",NULL};
    return member(name,methods);
}
bool niagram_ssr_cipher_available(const char *name){
    static const struct{const char *name,*mbed;} methods[]={
        {"aes-128-gcm","AES-128-GCM"},{"aes-192-gcm","AES-192-GCM"},{"aes-256-gcm","AES-256-GCM"},
        {"rc4","ARC4-128"},{"rc4-md5","ARC4-128"},{"rc4-md5-6","ARC4-128"},
        {"aes-128-cfb","AES-128-CFB128"},{"aes-192-cfb","AES-192-CFB128"},{"aes-256-cfb","AES-256-CFB128"},
        {"aes-128-ctr","AES-128-CTR"},{"aes-192-ctr","AES-192-CTR"},{"aes-256-ctr","AES-256-CTR"},
        {"bf-cfb","BLOWFISH-CFB64"},{"camellia-128-cfb","CAMELLIA-128-CFB128"},{"camellia-192-cfb","CAMELLIA-192-CFB128"},{"camellia-256-cfb","CAMELLIA-256-CFB128"}
    };size_t i;if(!name)return false;
    if(niagram_ss_aead_method(name)){
        if(sodium_init()<0||mbedtls_md_info_from_type(MBEDTLS_MD_MD5)==NULL||mbedtls_md_info_from_type(MBEDTLS_MD_SHA1)==NULL)return false;
        if(strcmp(name,"chacha20-ietf-poly1305")==0)return crypto_aead_chacha20poly1305_ietf_keybytes()==32&&crypto_aead_chacha20poly1305_ietf_npubbytes()==12;
        if(strcmp(name,"xchacha20-ietf-poly1305")==0)return crypto_aead_xchacha20poly1305_ietf_keybytes()==32&&crypto_aead_xchacha20poly1305_ietf_npubbytes()==24;
    }
    if(strcmp(name,"none")==0||strcmp(name,"table")==0)return mbedtls_md_info_from_type(MBEDTLS_MD_MD5)!=NULL;
    if(strcmp(name,"salsa20")==0||strcmp(name,"chacha20")==0||strcmp(name,"chacha20-ietf")==0)return sodium_init()>=0;
    for(i=0;i<sizeof(methods)/sizeof(methods[0]);i++)if(strcmp(name,methods[i].name)==0)return mbedtls_cipher_info_from_string(methods[i].mbed)!=NULL;
    return false;
}

static char *copy(struct niagram_ssr_bytes value){char *out=(char*)calloc(value.length+1,1);if(out&&value.length)memcpy(out,value.data,value.length);return out;}



static void release_config(struct server_config *config){if(!config)return;if(config->password)niagram_ssr_secret_zero(config->password,strlen(config->password));if(config->protocol_param)niagram_ssr_secret_zero(config->protocol_param,strlen(config->protocol_param));if(config->obfs_param)niagram_ssr_secret_zero(config->obfs_param,strlen(config->obfs_param));config_release(config);}
static struct server_config *configure(const struct niagram_ssr_options *options){
    struct server_config *c;if(!options||!options->remote_port||options->local_port<1024||!niagram_ssr_valid_text(options->host,253,false)||!niagram_ssr_valid_text(options->password,64,true)||!niagram_ssr_valid_text(options->method,40,false)||!niagram_ssr_valid_text(options->protocol,40,false)||!niagram_ssr_valid_text(options->obfs,40,false)||!niagram_ssr_valid_text(options->protocol_param,2048,true)||!niagram_ssr_valid_text(options->obfs_param,2048,true)||!niagram_ssr_valid_text(options->local_username,255,false)||!niagram_ssr_valid_text(options->local_password,255,false))return NULL;
    c=(struct server_config*)calloc(1,sizeof(*c));if(!c)return NULL;
    c->listen_host=strdup("127.0.0.1");c->listen_port=options->local_port;c->remote_host=copy(options->host);c->remote_port=options->remote_port;c->password=copy(options->password);c->method=copy(options->method);c->protocol=copy(options->protocol);c->protocol_param=copy(options->protocol_param);c->obfs=copy(options->obfs);c->obfs_param=copy(options->obfs_param);c->idle_timeout=60000;c->connect_timeout_ms=6000;c->udp_timeout=6000;c->udp=false;c->over_tls_enable=false;
    if(!c->listen_host||!c->remote_host||!c->password||!c->method||!c->protocol||!c->protocol_param||!c->obfs||!c->obfs_param||!niagram_ssr_valid_host(c->remote_host)||!niagram_ssr_cipher_available(c->method)||!niagram_ssr_protocol_available(c->protocol)||!niagram_ssr_obfs_available(c->obfs)||!niagram_ssr_valid_protocol_param(c->protocol,c->protocol_param)||!niagram_ssr_valid_obfs_param(c->obfs,c->obfs_param,c->remote_host)){release_config(c);return NULL;}
    /* Upstream's AEAD path is SS origin/plain. Reject mismatched SSR/plugin options
       before the fork can silently downgrade them; no cipher/obfs fallback. */
    if(niagram_ss_aead_method(c->method)&&(strcmp(c->protocol,"origin")!=0||strcmp(c->obfs,"plain")!=0||c->protocol_param[0]||c->obfs_param[0])){release_config(c);return NULL;}
    return c;
}
static bool publish_command(uv_async_t *command,void *scope){struct session *s=(struct session*)scope;bool publish;pthread_mutex_lock(&guard);publish=!s->stop_requested;if(publish)s->command=command;pthread_mutex_unlock(&guard);return publish;}
static void unpublish_command(void *scope){struct session *s=(struct session*)scope;pthread_mutex_lock(&guard);s->command=NULL;pthread_mutex_unlock(&guard);}
static void ready(int error,int borrowed_fd,uint16_t port,void *scope){
    struct session *s=(struct session*)scope;pthread_mutex_lock(&guard);
    if(error||borrowed_fd<0){s->error=error?error:UV_EINVAL;s->status=s->stop_requested?NIAGRAM_SSR_STOPPING:NIAGRAM_SSR_FAILED;}
    else if(!s->stop_requested){s->port=port;s->status=NIAGRAM_SSR_LISTENING;}
    pthread_cond_broadcast(&changed);pthread_mutex_unlock(&guard);
}
static void *worker(void *scope){
    struct session *s=(struct session*)scope;bool clean=false;int error=niagram_ssr_loop_run(s->config,&s->hooks,&clean);
    // config and credentials remain alive through the entire blocking core call and close callbacks.
    if(clean){release_config(s->config);s->config=NULL;niagram_ssr_secret_zero(&s->credentials,sizeof(s->credentials));}
    pthread_mutex_lock(&guard);s->clean=clean;s->error=error;s->finished=true;s->command=NULL;s->port=0;s->status=clean&&s->stop_requested&&(error==0||error==UV_ECANCELED)?NIAGRAM_SSR_STOPPED:NIAGRAM_SSR_FAILED;pthread_cond_broadcast(&changed);pthread_mutex_unlock(&guard);return NULL;
}
uint64_t niagram_ssr_start(const struct niagram_ssr_options *options){
    struct session *s;int error;pthread_once(&condition_once,initialize_condition);if(!condition_ready)return 0;
    pthread_mutex_lock(&guard);if(ever_started){pthread_mutex_unlock(&guard);return 0;}
    s=(struct session*)calloc(1,sizeof(*s));if(!s){pthread_mutex_unlock(&guard);return 0;}s->config=configure(options);if(!s->config){free(s);pthread_mutex_unlock(&guard);return 0;}
    memcpy(s->credentials.username,options->local_username.data,options->local_username.length);memcpy(s->credentials.password,options->local_password.data,options->local_password.length);s->credentials.username_length=options->local_username.length;s->credentials.password_length=options->local_password.length;
    s->hooks.credentials=&s->credentials;s->hooks.publish_command=publish_command;s->hooks.unpublish_command=unpublish_command;s->hooks.ready=ready;s->hooks.scope=s;s->status=NIAGRAM_SSR_STARTING;current=s;ever_started=true;
    error=pthread_create(&s->thread,NULL,worker,s);if(error){current=NULL;release_config(s->config);niagram_ssr_secret_zero(s,sizeof(*s));free(s);pthread_mutex_unlock(&guard);return 0;}pthread_mutex_unlock(&guard);return 1;
}
static void snapshot_locked(struct session *s,struct niagram_ssr_snapshot *out){out->status=s->status;out->error=s->error;out->port=s->port;out->thread_finished=s->finished;out->joined=s->joined;out->clean=s->clean;}
int niagram_ssr_snapshot(uint64_t id,struct niagram_ssr_snapshot *out){if(!out)return EINVAL;pthread_mutex_lock(&guard);if(id!=1||!current){pthread_mutex_unlock(&guard);return EINVAL;}snapshot_locked(current,out);pthread_mutex_unlock(&guard);return 0;}
static struct timespec deadline(unsigned int ms){struct timespec result;clock_gettime(CLOCK_MONOTONIC,&result);result.tv_sec+=ms/1000;result.tv_nsec+=(long)(ms%1000)*1000000L;if(result.tv_nsec>=1000000000L){result.tv_nsec-=1000000000L;result.tv_sec++;}return result;}
int niagram_ssr_await_ready(uint64_t id,unsigned int ms,struct niagram_ssr_snapshot *out){
    struct timespec until;if(!out||ms>30000)return EINVAL;until=deadline(ms);pthread_mutex_lock(&guard);if(id!=1||!current){pthread_mutex_unlock(&guard);return EINVAL;}
    while(current->status==NIAGRAM_SSR_STARTING&&!current->finished){int error=pthread_cond_timedwait(&changed,&guard,&until);if(error){snapshot_locked(current,out);pthread_mutex_unlock(&guard);return error;}}
    snapshot_locked(current,out);pthread_mutex_unlock(&guard);return 0;
}
int niagram_ssr_stop_and_await(uint64_t id,unsigned int ms,struct niagram_ssr_snapshot *out){
    struct session *s;struct timespec until;int error=0;if(!out||ms>30000)return EINVAL;until=deadline(ms);pthread_mutex_lock(&guard);s=current;if(id!=1||!s){pthread_mutex_unlock(&guard);return EINVAL;}
    s->stop_requested=true;if(!s->finished){s->status=NIAGRAM_SSR_STOPPING;if(s->command)error=uv_async_send(s->command);if(error){snapshot_locked(s,out);pthread_mutex_unlock(&guard);return error;}}
    while(!s->finished||s->joining){error=pthread_cond_timedwait(&changed,&guard,&until);if(error){snapshot_locked(s,out);pthread_mutex_unlock(&guard);return error;}}
    if(!s->joined){s->joining=true;pthread_mutex_unlock(&guard);error=pthread_join(s->thread,NULL);pthread_mutex_lock(&guard);s->joining=false;if(!error)s->joined=true;pthread_cond_broadcast(&changed);}
    snapshot_locked(s,out);if(!error&&!s->clean)error=EBUSY;pthread_mutex_unlock(&guard);return error;
}
