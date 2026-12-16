#define _GNU_SOURCE
#include <jni.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdio.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <termios.h>
#include <time.h>
#include <unistd.h>

extern char **environ;

static void throw_io(JNIEnv *env, const char *message) {
    jclass cls = (*env)->FindClass(env, "java/io/IOException");
    if (cls != NULL) (*env)->ThrowNew(env, cls, message);
}

static char **copy_argv(JNIEnv *env, jobjectArray input) {
    jsize count = (*env)->GetArrayLength(env, input);
    if (count < 1 || count > 512) return NULL;
    char **argv = calloc((size_t)count + 1, sizeof(char *));
    if (argv == NULL) return NULL;
    for (jsize i = 0; i < count; i++) {
        jstring value = (jstring)(*env)->GetObjectArrayElement(env, input, i);
        if (value == NULL) goto fail;
        const char *utf = (*env)->GetStringUTFChars(env, value, NULL);
        if (utf == NULL) {
            (*env)->DeleteLocalRef(env, value);
            goto fail;
        }
        argv[i] = strdup(utf);
        (*env)->ReleaseStringUTFChars(env, value, utf);
        (*env)->DeleteLocalRef(env, value);
        if (argv[i] == NULL || argv[i][0] == '\0') goto fail;
    }
    return argv;
fail:
    for (jsize i = 0; i < count; i++) free(argv[i]);
    free(argv);
    return NULL;
}

static char **copy_environment(const char *loader_path) {
    size_t count = 0;
    for (char **entry = environ; entry != NULL && *entry != NULL; entry++) count++;
    char **result = calloc(count + 2, sizeof(char *));
    if (result == NULL) return NULL;
    size_t out = 0;
    for (char **entry = environ; entry != NULL && *entry != NULL; entry++) {
        if (strncmp(*entry, "PROOT_LOADER=", 13) == 0 ||\n            strncmp(*entry, "LD_PRELOAD=", 11) == 0) continue;
        result[out] = strdup(*entry);
        if (result[out] == NULL) goto fail;
        out++;
    }
    size_t loader_length = strlen(loader_path) + sizeof("PROOT_LOADER=");
    result[out] = malloc(loader_length);
    if (result[out] == NULL) goto fail;
    snprintf(result[out], loader_length, "PROOT_LOADER=%s", loader_path);
    return result;
fail:
    for (size_t i = 0; i <= out; i++) free(result[i]);
    free(result);
    return NULL;
}

static void free_environment(char **environment) {
    if (environment == NULL) return;
    for (size_t i = 0; environment[i] != NULL; i++) free(environment[i]);
    free(environment);
}

static void free_argv(char **argv) {
    if (argv == NULL) return;
    for (size_t i = 0; argv[i] != NULL; i++) free(argv[i]);
    free(argv);
}

JNIEXPORT jlongArray JNICALL
Java_com_nexora_freehand_runtime_NativePty_start(JNIEnv *env, jclass clazz,
                                                  jobjectArray command, jstring loader) {
    (void)clazz;
    char **argv = copy_argv(env, command);
    if (argv == NULL) {
        throw_io(env, "Invalid or oversized terminal command.");
        return NULL;
    }

    const char *loader_path = (*env)->GetStringUTFChars(env, loader, NULL);
    if (loader_path == NULL) {
        free_argv(argv);
        return NULL;
    }

    char **child_environment = copy_environment(loader_path);
    if (child_environment == NULL) {
        (*env)->ReleaseStringUTFChars(env, loader, loader_path);
        free_argv(argv);
        throw_io(env, "Could not prepare the Linux process environment.");
        return NULL;
    }

    int master = posix_openpt(O_RDWR | O_NOCTTY | O_CLOEXEC);
    if (master < 0 || grantpt(master) != 0 || unlockpt(master) != 0) {
        int saved = errno;
        if (master >= 0) close(master);
        (*env)->ReleaseStringUTFChars(env, loader, loader_path);
        free_argv(argv);
        free_environment(child_environment);
        errno = saved;
        throw_io(env, "Could not allocate a Linux pseudo-terminal.");
        return NULL;
    }

    char slave_name[256];
    if (ptsname_r(master, slave_name, sizeof(slave_name)) != 0) {
        close(master);
        (*env)->ReleaseStringUTFChars(env, loader, loader_path);
        free_argv(argv);
        free_environment(child_environment);
        throw_io(env, "Could not resolve the pseudo-terminal slave.");
        return NULL;
    }

    pid_t pid = fork();
    if (pid < 0) {
        close(master);
        (*env)->ReleaseStringUTFChars(env, loader, loader_path);
        free_argv(argv);
        free_environment(child_environment);
        throw_io(env, "Could not fork the Linux terminal process.");
        return NULL;
    }

    if (pid == 0) {
        close(master);
        if (setsid() < 0) _exit(126);
        int slave = open(slave_name, O_RDWR);
        if (slave < 0) _exit(126);
        if (ioctl(slave, TIOCSCTTY, 0) < 0) _exit(126);
        if (dup2(slave, STDIN_FILENO) < 0 ||
            dup2(slave, STDOUT_FILENO) < 0 ||
            dup2(slave, STDERR_FILENO) < 0) _exit(126);
        if (slave > STDERR_FILENO) close(slave);
        execve(argv[0], argv, child_environment);
        _exit(127);
    }

    (*env)->ReleaseStringUTFChars(env, loader, loader_path);
    free_argv(argv);
    free_environment(child_environment);

    jlong values[2] = {(jlong)master, (jlong)pid};
    jlongArray result = (*env)->NewLongArray(env, 2);
    if (result == NULL) {
        kill(-pid, SIGKILL);
        close(master);
        return NULL;
    }
    (*env)->SetLongArrayRegion(env, result, 0, 2, values);
    return result;
}

JNIEXPORT jint JNICALL
Java_com_nexora_freehand_runtime_NativePty_read(JNIEnv *env, jclass clazz,
                                                 jint fd, jbyteArray target) {
    (void)clazz;
    jsize capacity = (*env)->GetArrayLength(env, target);
    if (capacity <= 0) return 0;
    jbyte *buffer = (*env)->GetByteArrayElements(env, target, NULL);
    if (buffer == NULL) return -1;
    ssize_t count;
    do { count = read(fd, buffer, (size_t)capacity); } while (count < 0 && errno == EINTR);
    if (count > 0) (*env)->SetByteArrayRegion(env, target, 0, (jsize)count, buffer);
    (*env)->ReleaseByteArrayElements(env, target, buffer, JNI_ABORT);
    return (jint)count;
}

JNIEXPORT jint JNICALL
Java_com_nexora_freehand_runtime_NativePty_write(JNIEnv *env, jclass clazz,
                                                  jint fd, jbyteArray source) {
    (void)clazz;
    jsize length = (*env)->GetArrayLength(env, source);
    jbyte *buffer = (*env)->GetByteArrayElements(env, source, NULL);
    if (buffer == NULL) return -1;
    jsize offset = 0;
    while (offset < length) {
        ssize_t count = write(fd, buffer + offset, (size_t)(length - offset));
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) break;
        offset += (jsize)count;
    }
    (*env)->ReleaseByteArrayElements(env, source, buffer, JNI_ABORT);
    return offset;
}

JNIEXPORT jboolean JNICALL
Java_com_nexora_freehand_runtime_NativePty_resize(JNIEnv *env, jclass clazz,
                                                   jint fd, jint columns, jint rows) {
    (void)env; (void)clazz;
    if (columns < 20 || columns > 500 || rows < 5 || rows > 300) return JNI_FALSE;
    struct winsize size;
    memset(&size, 0, sizeof(size));
    size.ws_col = (unsigned short)columns;
    size.ws_row = (unsigned short)rows;
    return ioctl(fd, TIOCSWINSZ, &size) == 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_nexora_freehand_runtime_NativePty_waitFor(JNIEnv *env, jclass clazz,
                                                    jint child, jlong timeout_ms) {
    (void)env; (void)clazz;
    if (timeout_ms < 0 || timeout_ms > 600000) return -2;
    int status = 0;
    const jlong interval_ns = 10 * 1000 * 1000;
    jlong elapsed = 0;
    while (elapsed <= timeout_ms * 1000000LL) {
        pid_t result = waitpid((pid_t)child, &status, WNOHANG);
        if (result == (pid_t)child) {
            if (WIFEXITED(status)) return WEXITSTATUS(status);
            if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
            return 255;
        }
        if (result < 0 && errno != EINTR) return -2;
        struct timespec pause = {.tv_sec = 0, .tv_nsec = interval_ns};
        nanosleep(&pause, NULL);
        elapsed += interval_ns;
    }
    return -1;
}

JNIEXPORT void JNICALL
Java_com_nexora_freehand_runtime_NativePty_terminate(JNIEnv *env, jclass clazz, jint child) {
    (void)env; (void)clazz;
    if (child <= 0) return;
    kill(-((pid_t)child), SIGHUP);
    int result = Java_com_nexora_freehand_runtime_NativePty_waitFor(env, clazz, child, 1500);
    if (result == -1) {
        kill(-((pid_t)child), SIGTERM);
        result = Java_com_nexora_freehand_runtime_NativePty_waitFor(env, clazz, child, 1000);
    }
    if (result == -1) {
        kill(-((pid_t)child), SIGKILL);
        (void)Java_com_nexora_freehand_runtime_NativePty_waitFor(env, clazz, child, 1000);
    }
}

JNIEXPORT void JNICALL
Java_com_nexora_freehand_runtime_NativePty_closeFd(JNIEnv *env, jclass clazz, jint fd) {
    (void)env; (void)clazz;
    if (fd >= 0) close(fd);
}
