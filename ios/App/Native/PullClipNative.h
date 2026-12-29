// The parts of the app that must be C: Python, JavaScriptCore for it, and the MP3 encoder.
#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/// Called from yt-dlp's thread while it downloads. Set before PCPythonStart.
extern void (^_Nullable PCProgressHandler)(NSString *job, int64_t done, int64_t total);

/// Starts the embedded Python, once. `home` holds its library, `paths` the app's own code, and
/// `cache` is where compiled code is kept. Returns an error text, or nil.
NSString *_Nullable PCPythonStart(NSString *home, NSArray<NSString *> *paths, NSString *cache);

/// pullclip_bridge.call(request): JSON in, JSON out. Blocks; call it on a thread of its own with
/// a large stack.
NSString *PCPythonCall(NSString *request);

/// Runs `code` in a fresh JavaScriptCore context and returns what it wrote with console.log.
NSString *_Nullable PCRunJavaScript(NSString *code, NSString *_Nullable *_Nonnull error);

/// LAME: 16-bit interleaved sound in, MP3 (192 kbit/s, constant) out.
@interface PCMP3Encoder : NSObject
- (nullable instancetype)initWithSampleRate:(int)sampleRate channels:(int)channels;
/// Nil when LAME fails.
- (nullable NSData *)encode:(const int16_t *)samples frames:(int)frames;
- (nullable NSData *)finish;
@end

NS_ASSUME_NONNULL_END
