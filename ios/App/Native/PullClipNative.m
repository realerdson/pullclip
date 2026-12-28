#import "PullClipNative.h"
#import <JavaScriptCore/JavaScriptCore.h>
#import <Python/Python.h>
#import "lame.h"

void (^PCProgressHandler)(NSString *, int64_t, int64_t) = nil;

#pragma mark - JavaScript

NSString *PCRunJavaScript(NSString *code, NSString **error) {
    @autoreleasepool {
        JSContext *context = [[JSContext alloc] init];
        __block NSString *problem = nil;
        context.exceptionHandler = ^(JSContext *ctx, JSValue *exception) { problem = [exception toString]; };
        NSMutableString *output = [NSMutableString string];
        JSValue *console = [JSValue valueWithNewObjectInContext:context];
        console[@"log"] = ^(JSValue *value) { [output appendFormat:@"%@\n", [value toString]]; };
        context[@"console"] = console;
        [context evaluateScript:code];
        if (problem) {
            *error = problem;
            return nil;
        }
        return output;
    }
}

#pragma mark - The _pullclip module

static PyObject *run_js(PyObject *self, PyObject *args) {
    const char *code;
    if (!PyArg_ParseTuple(args, "s", &code)) return NULL;
    NSString *source = [NSString stringWithUTF8String:code];
    NSString *output = nil, *error = nil;
    // Other Python threads go on while the script runs (it can take many seconds).
    Py_BEGIN_ALLOW_THREADS
    output = PCRunJavaScript(source, &error);
    Py_END_ALLOW_THREADS
    if (!output) {
        PyErr_SetString(PyExc_RuntimeError, (error ?: @"unknown error").UTF8String);
        return NULL;
    }
    return PyUnicode_FromString(output.UTF8String);
}

static PyObject *progress(PyObject *self, PyObject *args) {
    const char *job;
    long long done, total;
    if (!PyArg_ParseTuple(args, "sLL", &job, &done, &total)) return NULL;
    if (PCProgressHandler) PCProgressHandler([NSString stringWithUTF8String:job], done, total);
    Py_RETURN_NONE;
}

static PyMethodDef methods[] = {
    {"run_js", run_js, METH_VARARGS, "Runs JavaScript; returns what it logged."},
    {"progress", progress, METH_VARARGS, "Reports a download's bytes so far and in total."},
    {NULL, NULL, 0, NULL},
};
static struct PyModuleDef module = {PyModuleDef_HEAD_INIT, "_pullclip", NULL, -1, methods};
static PyObject *create_module(void) { return PyModule_Create(&module); }

#pragma mark - Python

static PyStatus add_path(PyConfig *config, NSString *path) {
    wchar_t *wide = Py_DecodeLocale(path.UTF8String, NULL);
    PyStatus status = PyWideStringList_Append(&config->module_search_paths, wide);
    PyMem_RawFree(wide);
    return status;
}

NSString *PCPythonStart(NSString *home, NSArray<NSString *> *paths, NSString *cache) {
    if (Py_IsInitialized()) return nil;
    PyImport_AppendInittab("_pullclip", create_module);

    PyPreConfig preconfig;
    PyPreConfig_InitIsolatedConfig(&preconfig);
    preconfig.utf8_mode = 1;
    PyStatus status = Py_PreInitialize(&preconfig);
    if (PyStatus_Exception(status)) return @(status.err_msg ?: "Python didn't start");

    PyConfig config;
    PyConfig_InitIsolatedConfig(&config);
    config.install_signal_handlers = 0;
    // Compiled code goes to `cache`: the app itself is read-only, and yt-dlp is slow to compile.
    config.write_bytecode = 1;
    status = PyConfig_SetBytesString(&config, &config.home, home.UTF8String);
    if (!PyStatus_Exception(status)) status = PyConfig_SetBytesString(&config, &config.pycache_prefix, cache.UTF8String);
    if (!PyStatus_Exception(status)) status = PyConfig_Read(&config);
    for (NSString *path in paths) {
        if (!PyStatus_Exception(status)) status = add_path(&config, path);
    }
    if (!PyStatus_Exception(status)) status = Py_InitializeFromConfig(&config);
    PyConfig_Clear(&config);
    if (PyStatus_Exception(status)) return @(status.err_msg ?: "Python didn't start");
    // Let go of Python's lock, so other threads can take it.
    PyEval_SaveThread();
    return nil;
}

NSString *PCPythonCall(NSString *request) {
    PyGILState_STATE gil = PyGILState_Ensure();
    NSString *answer = nil;
    PyObject *bridge = PyImport_ImportModule("pullclip_bridge");
    PyObject *result = bridge ? PyObject_CallMethod(bridge, "call", "s", request.UTF8String) : NULL;
    const char *text = result ? PyUnicode_AsUTF8(result) : NULL;
    if (text) answer = [NSString stringWithUTF8String:text];
    if (PyErr_Occurred()) {
        PyErr_Print();
        PyErr_Clear();
    }
    Py_XDECREF(result);
    Py_XDECREF(bridge);
    PyGILState_Release(gil);
    return answer ?: @"{\"error\": \"Python failed\", \"kind\": \"failed\"}";
}

#pragma mark - MP3

@implementation PCMP3Encoder {
    lame_t _lame;
}

- (instancetype)initWithSampleRate:(int)sampleRate channels:(int)channels {
    if (!(self = [super init])) return nil;
    _lame = lame_init();
    if (!_lame) return nil;
    lame_set_in_samplerate(_lame, sampleRate);
    lame_set_num_channels(_lame, channels);
    lame_set_mode(_lame, channels == 1 ? MONO : JOINT_STEREO);
    lame_set_VBR(_lame, vbr_off);
    lame_set_brate(_lame, 192);
    lame_set_quality(_lame, 5);
    lame_set_bWriteVbrTag(_lame, 0);
    lame_set_write_id3tag_automatic(_lame, 0);
    return lame_init_params(_lame) < 0 ? nil : self;
}

- (void)dealloc {
    if (_lame) lame_close(_lame);
}

- (NSData *)encode:(const int16_t *)samples frames:(int)frames {
    // LAME's own worst case.
    NSMutableData *mp3 = [NSMutableData dataWithLength:(NSUInteger)(frames * 1.25) + 7200];
    int written = lame_get_num_channels(_lame) == 2
        ? lame_encode_buffer_interleaved(_lame, (short *)samples, frames, mp3.mutableBytes, (int)mp3.length)
        : lame_encode_buffer(_lame, samples, NULL, frames, mp3.mutableBytes, (int)mp3.length);
    if (written < 0) return nil;
    mp3.length = (NSUInteger)written;
    return mp3;
}

- (NSData *)finish {
    NSMutableData *mp3 = [NSMutableData dataWithLength:7200];
    int written = lame_encode_flush(_lame, mp3.mutableBytes, (int)mp3.length);
    if (written < 0) return nil;
    mp3.length = (NSUInteger)written;
    return mp3;
}

@end
