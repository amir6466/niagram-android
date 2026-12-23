/* Actual production DNS completion/retention include; libuv/socket/timer/owner doubles, no OS resolver. */
#include <stddef.h>
#include <stdint.h>
#include <stdbool.h>
#include <stdlib.h>
#include <stdio.h>
#include <string.h>
#define AF_INET 2
#define AF_INET6 10
#define UV_EAI_FAIL (-3004)
#define UV_EAI_FAMILY (-3005)
#define CONTAINER_OF(p,type,member) ((type*)((char*)(p)-offsetof(type,member)))
static unsigned long checks;
#define CHECK(v) do{checks++;if(!(v)){fprintf(stderr,"DNS lifetime contract line %d after %lu checks\n",__LINE__,checks);exit(1);}}while(0)
typedef struct{int unused;}uv_loop_t;
typedef struct{int unused;}uv_getaddrinfo_t;
struct sockaddr_in{uint16_t sin_port;uint32_t address;};
struct sockaddr_in6{uint16_t sin6_port;uint8_t address[16];};
struct addrinfo{int ai_family;void *ai_addr;};
struct socket_ctx{struct{struct{uv_loop_t *loop;}tcp;}handle;union{struct sockaddr_in addr4;struct sockaddr_in6 addr6;}addr;union{uv_getaddrinfo_t getaddrinfo;}req;bool is_terminated,on_getaddrinfo_pending;int result,refs;void(*on_getaddrinfo)(struct socket_ctx*,int,const struct addrinfo*,void*);void *on_getaddrinfo_p;};
static int freed,timer_started,timer_stopped,callback_count,addresses_freed,immediate_error;static bool owner_alive,close_in_callback;static uv_getaddrinfo_t *pending_request;static void(*pending_callback)(uv_getaddrinfo_t*,int,struct addrinfo*);
static uint16_t htons(uint16_t n){return (uint16_t)((n>>8)|(n<<8));}
static void socket_ctx_add_ref(struct socket_ctx *s){CHECK(!freed);s->refs++;}
static void socket_ctx_release(struct socket_ctx *s){CHECK(!freed&&s->refs>0);if(--s->refs==0)freed++;}
static void socket_ctx_timer_start(struct socket_ctx *s){CHECK(!freed&&!s->is_terminated);timer_started++;}
static void socket_ctx_timer_stop(struct socket_ctx *s){CHECK(!freed&&!s->is_terminated);timer_stopped++;}
static void uv_freeaddrinfo(struct addrinfo *a){CHECK(a!=NULL);addresses_freed++;}
static int uv_getaddrinfo(uv_loop_t *loop,uv_getaddrinfo_t *req,void(*cb)(uv_getaddrinfo_t*,int,struct addrinfo*),const char *host,const char *service,const void *hints){(void)loop;(void)host;(void)service;(void)hints;if(immediate_error)return immediate_error;pending_request=req;pending_callback=cb;return 0;}
static void user_callback(struct socket_ctx *s,int status,const struct addrinfo *a,void *scope){(void)status;(void)a;(void)scope;CHECK(!freed&&owner_alive&&!s->is_terminated);callback_count++;if(close_in_callback){s->is_terminated=true;owner_alive=false;socket_ctx_release(s);}}
#include "niagram_ssr_dns_flow.inc"
static void test(int mode){
    struct socket_ctx *s=calloc(1,sizeof(*s));struct sockaddr_in address;struct addrinfo answer;CHECK(s!=NULL);s->refs=1;s->on_getaddrinfo=user_callback;
    freed=timer_started=timer_stopped=callback_count=addresses_freed=0;immediate_error=mode==3?-99:0;owner_alive=true;close_in_callback=mode==2||mode==3;pending_callback=NULL;pending_request=NULL;
    socket_ctx_getaddrinfo(s,"synthetic.invalid",443);
    if(mode==3){CHECK(freed==1&&s->refs==0&&!s->on_getaddrinfo_pending&&callback_count==1&&timer_started==0);free(s);return;}
    CHECK(s->refs==2&&!freed&&s->on_getaddrinfo_pending&&timer_started==1&&pending_callback!=NULL);
    if(mode==1||mode==4){s->is_terminated=true;owner_alive=false;socket_ctx_release(s);CHECK(!freed&&s->refs==1);}
    address.sin_port=0;address.address=0xc0000201;answer.ai_family=AF_INET;answer.ai_addr=&address;
    pending_callback(pending_request,mode==4?-125:0,mode==4?NULL:&answer);
    CHECK(!s->on_getaddrinfo_pending);CHECK(addresses_freed==(mode==4?0:1));
    if(mode==1||mode==4)CHECK(callback_count==0&&timer_stopped==0&&freed==1&&s->refs==0);
    else if(mode==2)CHECK(callback_count==1&&timer_stopped==1&&freed==1&&s->refs==0);
    else{CHECK(callback_count==1&&timer_stopped==1&&!freed&&s->refs==1);CHECK(s->addr.addr4.sin_port==htons(443));socket_ctx_release(s);CHECK(freed==1);}
    free(s);
}
int main(void){int mode;for(mode=0;mode<5;mode++)test(mode);printf("PASS %lu actual DNS lifetime/late-callback contracts with libuv/socket doubles; no DNS/sockets\n",checks);return 0;}
