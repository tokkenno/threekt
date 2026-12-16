// Chrome's sandbox may be unavailable on the CI runner.
config.set({
    browsers: ['ChromeHeadlessInput'],
    customLaunchers: {
        ChromeHeadlessInput: {
            base: 'ChromeHeadless',
            flags: process.env.CI ? ['--no-sandbox'] : [],
        },
    },
});
