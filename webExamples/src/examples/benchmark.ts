import { BenchmarkSuite, createReport } from '../benchmark/suite';

/**
 * Runs the five benchmark scenes in series at 1280 × 720 and shows the report, with buttons to send, copy or
 * download the result. The JVM app runs the same suite with `--example benchmark`.
 */
export function createExample(canvas: HTMLCanvasElement) {
    const container = canvas.parentElement!;
    if (getComputedStyle(container).position === 'static') container.style.position = 'relative';

    const progress = document.createElement('div');
    progress.setAttribute('role', 'status');
    progress.style.cssText = 'position:absolute;left:12px;top:12px;max-width:calc(100% - 24px);padding:8px 12px;' +
        'border-radius:8px;background:rgba(0,0,0,0.65);color:#fff;font:13px/1.4 system-ui,sans-serif;pointer-events:none';
    progress.textContent = 'Starting the benchmark…';
    container.append(progress);

    const report = document.createElement('iframe');
    report.title = 'Benchmark report';
    report.style.cssText = 'position:absolute;inset:0;width:100%;height:100%;border:0;background:#fff';
    report.hidden = true;
    container.append(report);

    let lastUpdate = 0;
    const suite = new BenchmarkSuite(canvas, (text, fraction) => {
        const now = performance.now();
        if (now - lastUpdate < 250) return;
        lastUpdate = now;
        progress.textContent = `Benchmark ${text} · ${Math.floor(fraction * 100)}%`;
    });

    return {
        render() {
            const result = suite.step();
            if (!result) return;
            progress.remove();
            report.srcdoc = createReport(result);
            report.hidden = false;
        },
        dispose() {
            suite.dispose();
            progress.remove();
            report.remove();
        },
    };
}
