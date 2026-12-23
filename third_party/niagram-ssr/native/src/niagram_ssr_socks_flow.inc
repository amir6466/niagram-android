/* Included only by the owned, pinned client.c adaptation. All functions run on its libuv loop. */
#define NIAGRAM_SOCKS_PENDING_MAX 65536u
static void niagram_socks_resume(struct tunnel_ctx *tunnel);
static void niagram_socks_wait(struct tunnel_ctx *tunnel){
    struct client_ctx *ctx=(struct client_ctx*)tunnel->data;
    ctx->stage=tunnel_stage_handshake;socket_ctx_read(tunnel->incoming,true);
}
static void niagram_socks_reply(struct tunnel_ctx *tunnel,uint8_t version,uint8_t status,bool close_after){
    struct client_ctx *ctx=(struct client_ctx*)tunnel->data;uint8_t reply[2]={version,status};
    ctx->stage=close_after?tunnel_stage_kill:tunnel_stage_handshake_replied;
    tunnel_socket_ctx_write(tunnel,tunnel->incoming,reply,sizeof(reply));
}
static void niagram_socks_resume(struct tunnel_ctx *tunnel){
    struct client_ctx *ctx=(struct client_ctx*)tunnel->data;
    size_t total=buffer_get_length(ctx->socks_pending),remaining=total;
    uint8_t *data=(uint8_t*)buffer_get_data(ctx->socks_pending);enum s5_result result;
    const struct niagram_ssr_credentials *credentials=niagram_ssr_loop_credentials(ctx->env);
    if(!credentials){tunnel->tunnel_shutdown(tunnel);return;}
    if(total==0){niagram_socks_wait(tunnel);return;}
    result=s5_parse(ctx->parser,&data,&remaining);
    buffer_shortened_to(ctx->socks_pending,total-remaining,remaining,true);
    if(result==s5_result_need_more){niagram_socks_wait(tunnel);return;}
    if(ctx->socks_phase==0){
        if(result!=s5_result_auth_select||!(s5_get_auth_methods(ctx->parser)&s5_auth_passwd)||s5_select_auth(ctx->parser,s5_auth_passwd)!=0){niagram_socks_reply(tunnel,5,255,true);return;}
        ctx->socks_phase=1;niagram_socks_reply(tunnel,5,2,false);return;
    }
    if(ctx->socks_phase==1){
        if(result!=s5_result_auth_verify||!niagram_s5_verify_password(ctx->parser,credentials->username,credentials->username_length,credentials->password,credentials->password_length)){niagram_socks_reply(tunnel,1,1,true);return;}
        ctx->socks_phase=2;niagram_socks_reply(tunnel,1,0,false);return;
    }
    if(ctx->socks_phase==2){
        size_t length=0;uint8_t *package;bool parsed;
        if(result!=s5_result_exec_cmd||s5_get_cmd(ctx->parser)!=s5_cmd_tcp_connect||s5_get_dport(ctx->parser)==0){tunnel->tunnel_shutdown(tunnel);return;}
        package=s5_address_package_create(ctx->parser,&malloc,&length);
        if(!package){tunnel->tunnel_shutdown(tunnel);return;}
        parsed=socks5_address_parse(package,length,tunnel->desired_addr,NULL);free(package);
        if(!parsed||(tunnel->desired_addr->addr_type==SOCKS5_ADDRTYPE_IPV4&&tunnel->desired_addr->addr.ipv4.s_addr==0)){tunnel->tunnel_shutdown(tunnel);return;}
        // Payload coalesced with CONNECT is retained; the parser never consumes application bytes.
        if(remaining)buffer_store(ctx->first_client_pkg,buffer_get_data(ctx->socks_pending),remaining);
        buffer_reset(ctx->socks_pending,true);ctx->socks_phase=3;do_socks5_reply_success(tunnel);return;
    }
    tunnel->tunnel_shutdown(tunnel);
}
static void do_s5_handshake(struct tunnel_ctx *tunnel){
    struct client_ctx *ctx=(struct client_ctx*)tunnel->data;struct socket_ctx *incoming=tunnel->incoming;size_t pending=buffer_get_length(ctx->socks_pending);
    if(incoming->result<=0||!incoming->buf||(size_t)incoming->result>incoming->buf->len||(size_t)incoming->result>NIAGRAM_SOCKS_PENDING_MAX-pending){tunnel->tunnel_shutdown(tunnel);return;}
    buffer_concatenate_raw(ctx->socks_pending,(const uint8_t*)incoming->buf->base,(size_t)incoming->result);niagram_socks_resume(tunnel);
}
static void do_wait_client_app_s5_request(struct tunnel_ctx *tunnel){
    // Called only after the preceding greeting/auth reply has completed; process retained bytes first.
    if(tunnel->incoming->result<0){tunnel->tunnel_shutdown(tunnel);return;}niagram_socks_resume(tunnel);
}
static void do_parse_s5_request_from_client_app(struct tunnel_ctx *tunnel){do_s5_handshake(tunnel);}
