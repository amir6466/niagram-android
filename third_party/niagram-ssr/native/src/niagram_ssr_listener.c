/* Derived from pinned src/client/listener.c (17677abc3c3c0992244b732c7b62397022dbbe79).
 * Copyright StrongLoop, Inc. All rights reserved.
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and
 * to permit persons to whom the Software is furnished to do so, subject to the following conditions:
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions
 * of the Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING
 * BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE
 * OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 * Niagram modification: explicit owned loopback listener; no DNS-bind, CLI, process signals, UDP, forced uv_stop
 * or unsynchronized external state mutation. This file replaces the upstream listener in this target only.
 */
#include "defs.h"
#include "tunnel.h"
#include "ssr_executive.h"
#include "ssr_client_api.h"
#include "niagram_ssr_core.h"
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <netinet/in.h>

struct ssr_client_state {
    uv_loop_t loop;
    uv_async_t command;
    uv_tcp_t listener;
    struct server_env_t *env;
    const struct niagram_ssr_loop_hooks *hooks;
    bool command_initialized,listener_initialized,shutting_down,published;
    int error_code;
};
static void niagram_shutdown(struct ssr_client_state *state){
    if(state->shutting_down)return;
    state->shutting_down=true;
    // The wrapper clears the published handle under its mutex before uv_close can invalidate it.
    if(state->published){state->hooks->unpublish_command(state->hooks->scope);state->published=false;}
    if(state->env)client_env_shutdown(state->env);
    if(state->listener_initialized&&!uv_is_closing((uv_handle_t*)&state->listener))uv_close((uv_handle_t*)&state->listener,NULL);
    if(state->command_initialized&&!uv_is_closing((uv_handle_t*)&state->command))uv_close((uv_handle_t*)&state->command,NULL);
}
static void command_cb(uv_async_t *command){niagram_shutdown((struct ssr_client_state*)command->data);}
static void incoming_cb(uv_stream_t *listener,int status){
    struct ssr_client_state *state=(struct ssr_client_state*)listener->data;
    if(state->shutting_down)return;
    if(status<0){state->error_code=status;niagram_shutdown(state);return;}
    client_tunnel_initialize(&state->listener,state->env->config->idle_timeout);
}
static int bound_fd(struct ssr_client_state *state,uint16_t port){
    uv_os_fd_t raw;struct sockaddr_in address;socklen_t length=sizeof(address);int type=0,accepting=0;socklen_t type_length=sizeof(type),accept_length=sizeof(accepting);
    if(uv_fileno((const uv_handle_t*)&state->listener,&raw)!=0)return -1;
    int fd=(int)raw;memset(&address,0,sizeof(address));
    if(getsockname(fd,(struct sockaddr*)&address,&length)!=0||length!=sizeof(address)||address.sin_family!=AF_INET||address.sin_addr.s_addr!=htonl(INADDR_LOOPBACK)||ntohs(address.sin_port)!=port)return -1;
    if(getsockopt(fd,SOL_SOCKET,SO_TYPE,&type,&type_length)!=0||type!=SOCK_STREAM)return -1;
    if(getsockopt(fd,SOL_SOCKET,SO_ACCEPTCONN,&accepting,&accept_length)!=0||accepting!=1)return -1;
    return fd; // Borrowed only during the readiness callback. The core retains ownership.
}
int niagram_ssr_loop_run(struct server_config *config,const struct niagram_ssr_loop_hooks *hooks,bool *clean){
    struct ssr_client_state *state=NULL;struct sockaddr_in address;int error=UV_EINVAL,fd=-1;
    if(clean)*clean=true;
    if(!config||!hooks||!clean||!hooks->publish_command||!hooks->unpublish_command||!hooks->ready||!hooks->credentials||!hooks->credentials->username_length||hooks->credentials->username_length>255||!hooks->credentials->password_length||hooks->credentials->password_length>255||!config->listen_host||strcmp(config->listen_host,"127.0.0.1")!=0||config->listen_port<1024||config->udp||config->over_tls_enable)return error;
    state=(struct ssr_client_state*)calloc(1,sizeof(*state));if(!state)return UV_ENOMEM;
    state->hooks=hooks;error=uv_loop_init(&state->loop);if(error!=0){free(state);return error;}*clean=false;
    state->env=ssr_cipher_env_create(config,state);if(!state->env||!state->env->cipher){error=UV_EINVAL;goto stopping;}
    state->loop.data=state->env;
    error=uv_async_init(&state->loop,&state->command,command_cb);if(error!=0)goto stopping;
    state->command_initialized=true;state->command.data=state;
    state->published=hooks->publish_command(&state->command,hooks->scope);
    if(!state->published){error=UV_ECANCELED;goto stopping;}
    error=uv_tcp_init(&state->loop,&state->listener);if(error!=0)goto stopping;
    state->listener_initialized=true;state->listener.data=state;
    error=uv_ip4_addr("127.0.0.1",config->listen_port,&address);if(error!=0)goto stopping;
    error=uv_tcp_bind(&state->listener,(const struct sockaddr*)&address,0);if(error!=0)goto stopping;
    error=uv_listen((uv_stream_t*)&state->listener,128,incoming_cb);if(error!=0)goto stopping;
    fd=bound_fd(state,config->listen_port);if(fd<0){error=UV_EINVAL;goto stopping;}
    hooks->ready(0,fd,config->listen_port,hooks->scope);
    uv_run(&state->loop,UV_RUN_DEFAULT);
    error=state->error_code;
    goto drained;
stopping:
    state->error_code=error;hooks->ready(error,-1,0,hooks->scope);niagram_shutdown(state);uv_run(&state->loop,UV_RUN_DEFAULT);
drained:
    if(state->published){hooks->unpublish_command(hooks->scope);state->published=false;}
    if(uv_loop_close(&state->loop)!=0){
        // Do not free a live libuv handle or its config. The process owner must report failure and end this worker.
        // This is deliberately not a successful stop, forced uv_stop, or a silently reusable session.
        return UV_EBUSY;
    }
    ssr_cipher_env_release(state->env);niagram_ssr_secret_zero(state,sizeof(*state));free(state);*clean=true;return error;
}
const struct niagram_ssr_credentials *niagram_ssr_loop_credentials(const struct server_env_t *env){const struct ssr_client_state *state=env?(const struct ssr_client_state*)env->data:NULL;return state?state->hooks->credentials:NULL;}
// The opaque state remains loop-owned. External callers use the wrapper's mutex-protected uv_async handle.
void ssr_run_loop_shutdown(struct ssr_client_state *state){if(state)niagram_shutdown(state);}
int ssr_get_listen_socket_fd(struct ssr_client_state *state){return state&&!state->shutting_down?bound_fd(state,state->env->config->listen_port):-1;}
int ssr_get_client_error_code(struct ssr_client_state *state){return state?state->error_code:UV_EINVAL;}
