"""Linux process-tree peaks. Use measure_process.py -- java ... or ProcessPeaks(pid) from Playwright."""
import subprocess
import sys
import threading
import psutil


class ProcessPeaks:
    """Sample sums across a root and its descendants. RSS can include shared pages repeatedly."""

    def __init__(self, pid):
        self.root = psutil.Process(pid)
        self.samples = 0
        self.peaks = [0, 0, 0]
        self.stop = threading.Event()
        self.thread = threading.Thread(target=self.sample, daemon=True)

    def sample(self):
        while not self.stop.is_set():
            try:
                tree = [self.root, *self.root.children(recursive=True)]
                stats = [p.memory_full_info() for p in tree]
                for i, key in enumerate(('rss', 'pss', 'uss')):
                    total = sum(getattr(v, key) for v in stats)
                    self.peaks[i] = max(self.peaks[i], total)
                self.samples += 1
            except (psutil.Error, OSError):
                pass
            self.stop.wait(.025)

    def __enter__(self):
        self.thread.start()
        return self

    def __exit__(self, *exc):
        self.stop.set()
        self.thread.join()
        values = [round(v / 1048576, 1) for v in self.peaks]
        print('samples', self.samples, 'RSS PSS USS MiB', values, file=sys.stderr)


if __name__ == '__main__':
    if len(sys.argv) < 3 or sys.argv[1] != '--':
        sys.exit('Expected -- command [args...]')
    with subprocess.Popen(sys.argv[2:]) as child, ProcessPeaks(child.pid):
        sys.exit(child.wait())
