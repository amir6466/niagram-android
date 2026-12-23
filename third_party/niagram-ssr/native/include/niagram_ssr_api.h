#ifndef NIAGRAM_SSR_API_H
#define NIAGRAM_SSR_API_H
#include <stddef.h>
#include <stdint.h>
#include <stdbool.h>
enum niagram_ssr_status {NIAGRAM_SSR_STARTING=1,NIAGRAM_SSR_LISTENING=2,NIAGRAM_SSR_STOPPING=3,NIAGRAM_SSR_STOPPED=4,NIAGRAM_SSR_FAILED=5};
struct niagram_ssr_bytes {const uint8_t *data;size_t length;};
struct niagram_ssr_options {
    struct niagram_ssr_bytes host,password,method,protocol,protocol_param,obfs,obfs_param,local_username,local_password;
    uint16_t remote_port,local_port;
};
struct niagram_ssr_snapshot {enum niagram_ssr_status status;int error;uint16_t port;bool thread_finished,joined,clean;};
/** One opaque monotonic session ID per private worker lifetime; never a Java-visible pointer. */
uint64_t niagram_ssr_start(const struct niagram_ssr_options *options);
int niagram_ssr_snapshot(uint64_t session,struct niagram_ssr_snapshot *out);
int niagram_ssr_await_ready(uint64_t session,unsigned int timeout_ms,struct niagram_ssr_snapshot *out);
int niagram_ssr_stop_and_await(uint64_t session,unsigned int timeout_ms,struct niagram_ssr_snapshot *out);
bool niagram_ssr_cipher_available(const char *name);
bool niagram_ssr_protocol_available(const char *name);
bool niagram_ssr_obfs_available(const char *name);
#endif
