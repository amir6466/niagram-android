/* Included by the owned tunnel.c. A DNS request is independent of its TCP handle's close callback. */
static void uv_socket_on_getaddrinfo_cb(uv_getaddrinfo_t *req,int status,struct addrinfo *ai){
    struct socket_ctx *socket=CONTAINER_OF(req,struct socket_ctx,req.getaddrinfo);
    socket->on_getaddrinfo_pending=false;
    if(socket->is_terminated){if(ai)uv_freeaddrinfo(ai);socket_ctx_release(socket);return;}
    socket->result=status;socket_ctx_timer_stop(socket);
    if(status==0){
        uint16_t port=socket->addr.addr4.sin_port;
        if(!ai)status=UV_EAI_FAIL;
        else if(ai->ai_family==AF_INET)socket->addr.addr4=*(const struct sockaddr_in*)ai->ai_addr;
        else if(ai->ai_family==AF_INET6)socket->addr.addr6=*(const struct sockaddr_in6*)ai->ai_addr;
        else status=UV_EAI_FAMILY;
        socket->addr.addr4.sin_port=port;socket->result=status;
    }
    if(socket->on_getaddrinfo)socket->on_getaddrinfo(socket,status,ai,socket->on_getaddrinfo_p);
    if(ai)uv_freeaddrinfo(ai);
    // The user callback may synchronously close its tunnel; retain the socket through the whole callback.
    socket_ctx_release(socket);
}
void socket_ctx_getaddrinfo(struct socket_ctx *socket,const char *hostname,uint16_t port){
    uv_loop_t *loop;int error;
    if(!socket||socket->is_terminated||socket->on_getaddrinfo_pending)return;
    loop=socket->handle.tcp.loop;socket->addr.addr4.sin_port=htons(port);
    socket_ctx_add_ref(socket);socket->on_getaddrinfo_pending=true;
    error=uv_getaddrinfo(loop,&socket->req.getaddrinfo,uv_socket_on_getaddrinfo_cb,hostname,NULL,NULL);
    if(error!=0){
        socket->on_getaddrinfo_pending=false;socket->result=error;
        if(!socket->is_terminated&&socket->on_getaddrinfo)socket->on_getaddrinfo(socket,error,NULL,socket->on_getaddrinfo_p);
        socket_ctx_release(socket);return;
    }
    socket_ctx_timer_start(socket);
}
