// Chrome's sandbox may be unavailable on the CI runner.
config.set({
    browsers: ['ChromeHeadlessMath'],
    customLaunchers: {
        ChromeHeadlessMath: {
            base: 'ChromeHeadless',
            flags: process.env.CI ? ['--no-sandbox'] : [],
        },
    },
});
