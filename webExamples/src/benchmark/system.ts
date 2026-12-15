/**
 * What the browser tells about the machine beyond WebGL, as `BenchmarkSystem` in jvmExamples does on the JVM.
 * Browsers hide the CPU model and the video memory, round the system memory and expose some values only through
 * asynchronous APIs, so [collectSystem] starts with the suite and its answer is read when the suite finishes.
 */
export interface BrowserSystem {
    os: string;
    arch: string | null;
    /** From WebGPU: vendor and architecture of the adapter, when the browser has them. */
    adapter: { vendor: string; architecture: string } | null;
}

interface UserAgentData {
    platform?: string;
    mobile?: boolean;
    getHighEntropyValues?(hints: string[]): Promise<Record<string, unknown>>;
}

interface AdapterInfo { vendor?: string; architecture?: string }

export async function collectSystem(): Promise<BrowserSystem> {
    const data = (navigator as Navigator & { userAgentData?: UserAgentData }).userAgentData;
    let os = data?.platform ? data.platform + (data.mobile ? ' (mobile)' : '') : navigator.platform || 'Unknown';
    let arch: string | null = null;
    try {
        const values = await data?.getHighEntropyValues?.(['architecture', 'bitness', 'platformVersion', 'model']);
        if (values) {
            if (values.platformVersion) os += ' ' + values.platformVersion;
            if (values.model) os += ' · ' + values.model;
            if (values.architecture) arch = String(values.architecture) + (values.bitness ? '-' + values.bitness : '');
        }
    } catch { /* The browser may refuse the hints. */ }

    let adapter: BrowserSystem['adapter'] = null;
    try {
        const gpu = (navigator as Navigator & { gpu?: { requestAdapter(options?: { powerPreference?: string }): Promise<{ info?: AdapterInfo } | null> } }).gpu;
        const info = (await gpu?.requestAdapter({ powerPreference: 'high-performance' }))?.info;
        if (info) adapter = { vendor: info.vendor ?? '', architecture: info.architecture ?? '' };
    } catch { /* WebGPU is missing or disabled. */ }
    return { os, arch, adapter };
}

/** The system memory in MiB that `navigator.deviceMemory` rounds to a power of two and caps, often at 8 GiB. */
export function deviceMemoryMB(): number | null {
    const gigabytes = (navigator as Navigator & { deviceMemory?: number }).deviceMemory;
    return gigabytes ? Math.round(gigabytes * 1024) : null;
}

/** The JavaScript heap limit in MiB, which only Chromium reports. */
export function heapMB(): number | null {
    const memory = (performance as Performance & { memory?: { jsHeapSizeLimit: number } }).memory;
    return memory ? Math.round(memory.jsHeapSizeLimit / (1024 * 1024)) : null;
}
