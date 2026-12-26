/**
 * Workaround for Safari 27.2 / iOS 27.2.x white-screen bug (WebKit bug 329421, CMP-10986).
 *
 * WebKit's JIT corrupts f32/f64 arguments (passing NaN) when a strict-mode JavaScript
 * tail call invokes a WebAssembly export. Skiko's `skiko.mjs` wraps every Skia Wasm
 * export in a strict-mode arrow tail call:
 *   export let X = (...a) => (X = loadedWasm._["X"])(...a)
 *
 * Rewriting each wrapper to invoke the Wasm export inside a `try { return ... } catch (e) { throw e; }`
 * block moves the call out of ES6 tail-call position and is preserved by Terser during
 * production minification.
 *
 * Remove this loader and `composeApp/webpack.config.d/skiko-no-tail-call.js` once WebKit
 * ships the fix across supported Safari versions or Skiko stops emitting tail-call wrappers.
 */
const WRAPPER_REGEX =
    /^(export let ([A-Za-z0-9_$]+) = \(\.\.\.([A-Za-z0-9_$]+)\) => )\(\2 = loadedWasm\._\["\2"\]\)\(\.\.\.\3\)(;?)$/gm;

module.exports = function skikoNoTailCallLoader(source) {
    let replacements = 0;
    const rewritten = source.replace(
        WRAPPER_REGEX,
        (_, prefix, fnName, argsName, semi) => {
            replacements += 1;
            return `${prefix}{ try { return (${fnName} = loadedWasm._["${fnName}"])(...${argsName}); } catch (e) { throw e; } }${semi}`;
        }
    );

    if (replacements === 0) {
        throw new Error(
            `skiko-no-tail-call-loader matched 0 wrappers in ${this.resourcePath}. ` +
            `Skiko may have changed its wrapper format or stopped emitting tail-call wrappers.`
        );
    }

    return rewritten;
};
