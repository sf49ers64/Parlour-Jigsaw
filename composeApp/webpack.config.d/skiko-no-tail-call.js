// Registers the Safari 27.2 / iOS 27.2 Skiko tail-call workaround (WebKit bug 329421, CMP-10986)
// and verifies after minification that no strict-mode JS-to-Wasm tail-call wrappers survive.
const fs = require('fs');
const path = require('path');

const loaderPath = path.resolve(
    __dirname,
    '../../../../composeApp/webpack/skiko-no-tail-call-loader.cjs'
);

if (!fs.existsSync(loaderPath)) {
    throw new Error(`Expected Skiko tail-call workaround loader at ${loaderPath}`);
}

config.module = config.module || {};
config.module.rules = config.module.rules || [];
config.module.rules.push({
    test: /[\\/]skiko\.mjs$/,
    use: [loaderPath],
});

config.plugins = config.plugins || [];
config.plugins.push({
    apply(compiler) {
        const { Compilation, WebpackError } = compiler.webpack;
        // Matches both unminified `loadedWasm._["fn"]` and Terser-minified `loadedWasm._.fn`
        // tail-call arrow wrappers targeting Skiko Wasm exports.
        const survivingTailCallRegex =
            /\(\.\.\.[A-Za-z0-9_$]+\)\s*=>\s*\([A-Za-z0-9_$]+\s*=\s*[A-Za-z0-9_$]+\._(?:\.[A-Za-z0-9_$]+|\["[^"]+"\])\)\(\.\.\.[A-Za-z0-9_$]+\)/;

        compiler.hooks.thisCompilation.tap('SkikoNoTailCallVerifyPlugin', (compilation) => {
            compilation.hooks.processAssets.tap(
                {
                    name: 'SkikoNoTailCallVerifyPlugin',
                    stage: Compilation.PROCESS_ASSETS_STAGE_REPORT,
                },
                (assets) => {
                    for (const [name, asset] of Object.entries(assets)) {
                        if (!name.endsWith('.js') && !name.endsWith('.mjs')) continue;
                        const content = asset.source().toString();
                        const match = survivingTailCallRegex.exec(content);
                        if (match) {
                            compilation.errors.push(
                                new WebpackError(
                                    `SkikoNoTailCallVerifyPlugin: Found surviving tail-call Wasm wrapper in ${name}: ${match[0]}`
                                )
                            );
                        }
                    }
                }
            );
        });
    },
});
