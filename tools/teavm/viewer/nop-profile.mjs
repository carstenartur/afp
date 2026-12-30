// SPDX-License-Identifier: MIT
// Explicit, local subset of NopProfile.java. Only configured columns or slices
// can become labels. Reject a bad record as a unit, without quoting its data.
import cp500 from './cp500.mjs'

const utf8 = new TextDecoder('utf-8', {fatal:true, ignoreBOM:true})
const encoder = new TextEncoder()
const unsafe = /[\p{Cc}\p{Cf}\p{Cs}\p{Zl}\p{Zp}]/u
const invalid = () => { throw Error('Invalid or unsupported NOP profile.') }
const malformed = () => { throw Error('Invalid matching NOP record.') }

// National punctuation and letters relative to the viewer's IBM500 table.
// As on the JVM, IBM273 byte BC denotes a macron. Controls are never displayed.
const table = changes => Array.from(cp500, (c,i) => changes[i] ?? c).join('')
const ebcdic = new Map([
  ['IBM500', cp500],
  ['IBM273', table({0x43:'{',0x4a:'Ä',0x59:'~',0x5a:'Ü',0x63:'[',0x6a:'ö',0x7c:'§',
    0xa1:'ß',0xb5:'@',0xc0:'ä',0xcc:'¦',0xd0:'ü',0xdc:'}',0xe0:'Ö',0xec:'\\',0xfc:']'})],
  ['IBM037', table({0x4a:'¢',0x4f:'|',0x5a:'!',0x5f:'¬',0xb0:'^',0xba:'[',0xbb:']'})]
])

function properties(text) {
  if (typeof text !== 'string' || text.length > 65536 || encoder.encode(text).length > 65536) invalid()
  const options = new Map()
  for (const line of text.split(/\r\n?|\n/)) {
    if (/^[ \t\f]*([#!]|$)/.test(line)) continue
    // Restrict Java properties to literal key=value lines. Escapes and
    // continuation lines would otherwise change the intended match.
    const pair = /^[ \t\f]*([A-Za-z]+)[ \t\f]*=[ \t\f]*(.*)$/.exec(line)
    if (!pair || !pair[2] || pair[2].includes('\\') || unsafe.test(pair[2]) || options.has(pair[1])) invalid()
    options.set(pair[1], pair[2])
  }
  return options
}

function signature(options, alphabet) {
  let bytes
  if (options.has('signatureHex')) {
    const hex = options.get('signatureHex')
    options.delete('signatureHex')
    if (hex.length > 512 || !/^(?:[a-fA-F0-9]{2})+$/.test(hex)) invalid()
    bytes = Uint8Array.from(hex.match(/../g), pair => parseInt(pair,16))
  } else {
    const literal = options.get('signature')
    options.delete('signature')
    if (!literal || literal.length > 256) invalid()
    bytes = alphabet ? Uint8Array.from(literal, c => {
      const b = alphabet.indexOf(c)
      if (b < 0) invalid()
      return b
    }) : encoder.encode(literal)
  }
  if (bytes.length > 256) invalid()
  return bytes
}

function date(value) {
  if (!/^\d{8}$/.test(value)) malformed()
  const iso = value.slice(0,4)+'-'+value.slice(4,6)+'-'+value.slice(6)
  const parsed = new Date(iso+'T00:00:00Z')
  if (!Number.isFinite(parsed.getTime()) || !parsed.toISOString().startsWith(iso)) malformed()
  return iso
}

export function parseNopProfile(text) {
  const options = properties(text)
  function take(key, fallback) {
    const value = options.get(key) ?? fallback
    options.delete(key)
    if (!value) invalid()
    return value
  }
  const name = take('name'), scope = take('scope','ANY').toUpperCase()
  if (!name.trim() || name.length > 128 || take('multipart','false') !== 'false') invalid()
  if (!['ANY','DOCUMENT','PAGE_GROUP','PAGE'].includes(scope)) invalid()
  const encoding = take('encoding','UTF-8').toUpperCase()
  const alphabet = ebcdic.get(encoding)
  if (encoding !== 'UTF-8' && !alphabet) invalid()
  const prefix = signature(options, alphabet)
  const format = take('format').toLowerCase()
  if (format !== 'delimited' && format !== 'fixed') invalid()
  const fixed = format === 'fixed'
  const separator = fixed ? null : take('separator','|')
  const spec = take(fixed ? 'fields' : 'columns').split(',',17)
  if (options.size || spec.length > 16 || separator?.length > 32) invalid()
  const fields = spec.map(item => {
    const [key,start,size,kind,extra] = fixed ? item.split(':',5) : [item]
    if (!key.trim() || key.length > 128) invalid()
    if (!fixed) return {key}
    if (!/^\d+$/.test(start) || !/^\d+$/.test(size) || extra !== undefined ||
        (kind !== undefined && kind !== 'yyyyMMdd')) invalid()
    const offset = Number(start), width = Number(size)
    if (width < 1 || width > 4096 || offset+width > 65527 || (kind && width !== 8)) invalid()
    return {key, offset, width, kind}
  })

  function decode(bytes) {
    if (alphabet) return Array.from(bytes, b => alphabet[b]).join('')
    try { return utf8.decode(bytes) } catch { malformed() }
  }

  return (data, owner='ANY') => {
    if (scope !== 'ANY' && owner !== scope) return []
    if (data.length < prefix.length || !prefix.every((b,i) => data[i] === b)) return []
    if (data.length > 65527) malformed()
    const parts = fixed ? null : decode(data.subarray(prefix.length)).split(separator, fields.length+1)
    if (parts && parts.length !== fields.length) malformed()
    return fields.map(({key,offset,width,kind}, i) => {
      if (fixed && offset+width > data.length) malformed()
      const value = fixed ? decode(data.subarray(offset,offset+width)) : parts[i]
      if (value.length > 1024 || unsafe.test(value)) malformed()
      return key + ' = ' + (kind ? date(value) : value)
    })
  }
}
