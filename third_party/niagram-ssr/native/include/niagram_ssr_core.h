#ifndef NIAGRAM_SSR_CORE_H
#define NIAGRAM_SSR_CORE_H
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <uv.h>
struct server_config;
struct server_env_t;
struct s5_ctx;
/* Upstream common.h can include its original s5.h before the patched client header. */
bool niagram_s5_verify_password(struct s5_ctx *cx,const uint8_t *user,size_t user_length,
                              const uint8_t *password,size_t password_length);
struct niagram_ssr_credentials {
    uint8_t username[255],password[255];
    size_t username_length,password_length;
};
/** All callbacks execute on the owning loop thread. The caller keeps hooks/config alive until return. */
struct niagram_ssr_loop_hooks {
    const struct niagram_ssr_credentials *credentials;
    bool (*publish_command)(uv_async_t *command,void *scope);
    void (*unpublish_command)(void *scope);
    void (*ready)(int error,int borrowed_fd,uint16_t port,void *scope);
    void *scope;
};
int niagram_ssr_loop_run(struct server_config *config,const struct niagram_ssr_loop_hooks *hooks,bool *clean);
const struct niagram_ssr_credentials *niagram_ssr_loop_credentials(const struct server_env_t *env);
void niagram_ssr_secret_zero(void *data,size_t length);
#endif
