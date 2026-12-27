// One memory-only Little CMS reactor per document. No host files or directories.
export async function createCmykTransform(profile) {
  const bytes = new Uint8Array(await profile.arrayBuffer())
  if (bytes.length < 132 || bytes.length > 16777216 || new DataView(bytes.buffer).getUint32(0) !== bytes.length)
    throw new Error('Invalid CMYK profile length')
  const response = await fetch(new URL('./icc.wasm', import.meta.url))
  if (!response.ok) throw new Error('Cannot load ICC converter')
  const denied = () => 8 // WASI EBADF, including preopened directories
  const {instance} = await WebAssembly.instantiate(await response.arrayBuffer(), {
    wasi_snapshot_preview1: {
      clock_time_get: denied, fd_close: denied, fd_fdstat_get: denied, fd_fdstat_set_flags: denied,
      fd_prestat_get: denied, fd_prestat_dir_name: denied, fd_read: denied, fd_seek: denied,
      fd_write: denied, path_open: denied, path_remove_directory: denied, path_unlink_file: denied,
      proc_exit() { throw new Error('ICC converter stopped') }
    }
  })
  const api = instance.exports
  api._initialize()
  const address = api.reserve(bytes.length)
  if (!address) throw new Error('Cannot allocate CMYK profile')
  new Uint8Array(api.memory.buffer, address, bytes.length).set(bytes)
  if (!api.configure()) throw new Error('Invalid or unsupported CMYK ICC device profile')
  // Preview consumes this view synchronously before the next batch.
  return packed => {
    if (packed.length % 4 || packed.length > 65536) throw new Error('Invalid CMYK batch')
    new Uint8Array(api.memory.buffer, api.buffer(), packed.length).set(packed)
    const count = packed.length / 4
    const result = api.convert(count)
    if (!result) throw new Error('CMYK ICC conversion failed')
    return new Uint8Array(api.memory.buffer, result, count * 3)
  }
}
