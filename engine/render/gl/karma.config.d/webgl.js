// Browser tests draw with WebGL2. Headless Chrome provides it through SwiftShader, its software renderer, only
// when it is explicitly allowed, so the tests use SwiftShader locally and in CI and draw the same pixels.
// Headless Chrome picks SwiftShader by itself: since Chrome 159, `--use-angle=swiftshader` and
// `--ignore-gpu-blocklist` make its GPU process fail to start, which leaves the tests without WebGL2.
config.set({
    // The PMREM cache test builds two cubemaps on SwiftShader.
    client: { mocha: { timeout: 10000 } },
    browsers: ['ChromeHeadlessWebGL'],
    customLaunchers: {
        ChromeHeadlessWebGL: {
            base: 'ChromeHeadless',
            flags: [
                '--enable-unsafe-swiftshader',
                // AppArmor on Ubuntu 24.04 runners can block Chrome's sandbox; CI machines are disposable.
                ...(process.env.CI ? ['--no-sandbox'] : []),
            ],
        },
    },
});
