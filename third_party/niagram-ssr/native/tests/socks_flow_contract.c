/* Executes the exact production negotiation include with explicit buffer/tunnel/address doubles. */
#include "s5.h"
#include <stdint.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdlib.h>
#include <stdio.h>
#include <string.h>
static unsigned long checks;
#define CHECK(v) do{checks++;if(!(v)){fprintf(stderr,"flow contract line %d after %lu checks\n",__LINE__,checks);exit(1);}}while(0)
#define SOCKS5_ADDRTYPE_IPV4 1
enum tunnel_stage{tunnel_stage_handshake,tunnel_stage_handshake_replied,tunnel_stage_kill,tunnel_stage_s5_response_done};
struct buffer_t{uint8_t bytes[65536];size_t length;};
struct input_buffer{char *base;size_t len;};
struct socket_ctx{int result;struct input_buffer *buf;};
struct address{int addr_type;union{struct{uint32_t s_addr;}ipv4;}addr;};
struct niagram_ssr_credentials{uint8_t username[255],password[255];size_t username_length,password_length;};
struct server_env_t{const struct niagram_ssr_credentials *credentials;};
struct client_ctx{struct s5_ctx *parser;struct buffer_t *socks_pending,*first_client_pkg;unsigned int socks_phase;enum tunnel_stage stage;struct server_env_t *env;};
struct tunnel_ctx{void *data;struct socket_ctx *incoming;struct address *desired_addr;void(*tunnel_shutdown)(struct tunnel_ctx*);bool wants_read,has_reply,closed,ready;uint8_t replies[8];size_t reply_length;};
static size_t buffer_get_length(const struct buffer_t *b){return b->length;}
static const uint8_t *buffer_get_data(const struct buffer_t *b){return b->bytes;}
static void buffer_shortened_to(struct buffer_t *b,size_t begin,size_t length,bool erase){size_t old=b->length;CHECK(begin+length<=old);memmove(b->bytes,b->bytes+begin,length);b->length=length;if(erase&&old>length)memset(b->bytes+length,0,old-length);}
static void buffer_reset(struct buffer_t *b,bool erase){if(erase)memset(b->bytes,0,b->length);b->length=0;}
static void buffer_store(struct buffer_t *b,const uint8_t *data,size_t length){CHECK(length<=sizeof(b->bytes));memcpy(b->bytes,data,length);b->length=length;}
static void buffer_concatenate_raw(struct buffer_t *b,const uint8_t *data,size_t length){CHECK(length<=sizeof(b->bytes)-b->length);memcpy(b->bytes+b->length,data,length);b->length+=length;}
static const struct niagram_ssr_credentials *niagram_ssr_loop_credentials(const struct server_env_t *env){return env->credentials;}
static struct tunnel_ctx *active;
static void socket_ctx_read(struct socket_ctx *s,bool timeout){(void)s;(void)timeout;active->wants_read=true;}
static void tunnel_socket_ctx_write(struct tunnel_ctx *t,struct socket_ctx *s,const void *bytes,size_t length){(void)s;CHECK(length==2&&t->reply_length+length<=sizeof(t->replies));memcpy(t->replies+t->reply_length,bytes,length);t->reply_length+=length;t->has_reply=true;t->wants_read=false;}
static void shutdown_tunnel(struct tunnel_ctx *t){t->closed=true;t->wants_read=false;}
static bool socks5_address_parse(const uint8_t *bytes,size_t length,struct address *address,size_t *offset){(void)offset;CHECK(length==7&&bytes[0]==1);address->addr_type=1;memcpy(&address->addr.ipv4.s_addr,bytes+1,4);return true;}
static void do_socks5_reply_success(struct tunnel_ctx *t){struct client_ctx *c=(struct client_ctx*)t->data;CHECK(c->socks_phase==3);t->ready=true;t->wants_read=false;c->stage=tunnel_stage_s5_response_done;}
#include "niagram_ssr_socks_flow.inc"
static void test(size_t chunk,bool accepted,bool offer_password){
    uint8_t wire[]={5,2,0,2,1,3,'u','s','r',3,'p','w','d',5,1,0,1,192,0,2,1,1,187,0xaa,0xbb};
    struct niagram_ssr_credentials credentials;struct server_env_t env;struct client_ctx client;struct tunnel_ctx tunnel;struct socket_ctx input;struct input_buffer buffer;struct address address;size_t position=0,last_end=0;
    memset(&credentials,0,sizeof(credentials));memcpy(credentials.username,"usr",3);memcpy(credentials.password,"pwd",3);credentials.username_length=credentials.password_length=3;env.credentials=&credentials;
    memset(&client,0,sizeof(client));client.parser=s5_ctx_create();client.socks_pending=calloc(1,sizeof(*client.socks_pending));client.first_client_pkg=calloc(1,sizeof(*client.first_client_pkg));client.env=&env;CHECK(client.parser&&client.socks_pending&&client.first_client_pkg);
    memset(&tunnel,0,sizeof(tunnel));memset(&input,0,sizeof(input));memset(&address,0,sizeof(address));tunnel.data=&client;tunnel.incoming=&input;tunnel.desired_addr=&address;tunnel.tunnel_shutdown=shutdown_tunnel;active=&tunnel;tunnel.wants_read=true;if(!accepted)wire[12]='x';if(!offer_password)wire[3]=0;
    while(!tunnel.closed&&!tunnel.ready){
        if(tunnel.has_reply){tunnel.has_reply=false;input.result=0;if(client.stage==tunnel_stage_kill)shutdown_tunnel(&tunnel);else do_wait_client_app_s5_request(&tunnel);continue;}
        CHECK(tunnel.wants_read&&position<sizeof(wire));{size_t length=sizeof(wire)-position;if(length>chunk)length=chunk;buffer.base=(char*)wire+position;buffer.len=length;input.buf=&buffer;input.result=(int)length;tunnel.wants_read=false;position+=length;last_end=position;if(client.socks_phase==2)do_parse_s5_request_from_client_app(&tunnel);else do_s5_handshake(&tunnel);}
    }
    CHECK(tunnel.ready==accepted);CHECK(tunnel.closed!=accepted);CHECK(tunnel.reply_length==(offer_password?4:2));CHECK(tunnel.replies[0]==5&&tunnel.replies[1]==(offer_password?2:255));if(offer_password)CHECK(tunnel.replies[2]==1&&tunnel.replies[3]==(accepted?0:1));
    if(accepted){CHECK(s5_get_dport(client.parser)==443);CHECK(client.first_client_pkg->length==(last_end>23?last_end-23:0));CHECK(memcmp(client.first_client_pkg->bytes,wire+23,client.first_client_pkg->length)==0);}
    s5_ctx_release(client.parser);free(client.socks_pending);free(client.first_client_pkg);
}
int main(void){size_t chunk;for(chunk=1;chunk<=25;chunk++){test(chunk,true,true);test(chunk,false,true);test(chunk,false,false);}printf("PASS %lu actual client negotiation-flow checks with buffer/tunnel/address doubles; no sockets\n",checks);return 0;}
