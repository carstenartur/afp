// SPDX-License-Identifier: MIT
import assert from 'node:assert/strict'
import {parseNopProfile} from '../../target/viewer/nop-profile.mjs'

const bytes = text => new TextEncoder().encode(text)
const hex = data => Buffer.from(data, 'hex')
const profile = 'name=Mail\nformat=delimited\nsignature=ACME:\nscope=PAGE\ncolumns=id,batch'
const mail = parseNopProfile(profile)
const record = bytes('ACME:7123|001')
assert.deepEqual(mail(record, 'PAGE'), ['id = 7123', 'batch = 001'])
assert.deepEqual(mail(bytes('ACME:ä|'), 'PAGE'), ['id = ä', 'batch = '])
assert.deepEqual(mail(bytes('ACME'), 'PAGE'), [])
assert.deepEqual(mail(bytes('other:private'), 'PAGE'), [])
assert.deepEqual(mail(record, 'PAGE_GROUP'), [])
assert.deepEqual(mail(record), [])
for (const bad of [bytes('ACME:private'), bytes('ACME:private|a|b'), bytes('ACME:private|\u202e'),
                   bytes('ACME:private|\n'), hex('41434d453aff7c31'), bytes('ACME:private|'+'a'.repeat(1025))]) {
  assert.throws(() => mail(bad, 'PAGE'), error => !error.message.includes('private'))
}
assert.deepEqual(mail(record, 'PAGE'), ['id = 7123', 'batch = 001'])
const binary = parseNopProfile('! Example\r\nname = Example\r\nformat=delimited\r\n' +
  'signatureHex=ff00\r\ncolumns=zone,id\r\nseparator=.+')
assert.deepEqual(binary(hex('ff00412e2b42')), ['zone = A', 'id = B'])

// Use the same synthetic archive as the JVM test. Offsets include the signature.
const archive = parseNopProfile('name=Archive\nformat=fixed\nsignature=ARC\nscope=PAGE_GROUP\n' +
  'encoding=IBM273\nfields=id:3:4,date:7:8:yyyyMMdd')
const valid = hex('c1d9c3e0f1f2f3f2f0f2f4f0f2f2f9')
assert.deepEqual(archive(valid, 'PAGE_GROUP'), ['id = Ö123', 'date = 2024-02-29'])
assert.deepEqual(archive(valid, 'PAGE'), [])
assert.throws(() => archive(valid.subarray(0, 7), 'PAGE_GROUP'))
assert.throws(() => archive(hex('c1d9c3e0f1f2f3f2f0f2f3f0f2f2f9'), 'PAGE_GROUP'))
const fixed = 'name=A\nformat=fixed\nsignature=A\nfields=x:1:2'
assert.deepEqual(parseNopProfile(fixed)(bytes('Aésecret')), ['x = é'])
assert.throws(() => parseNopProfile(fixed)(bytes('A €')))
assert.throws(() => parseNopProfile(fixed)(bytes('A'+'x'.repeat(65527))))
assert.deepEqual(parseNopProfile(fixed)(hex('414142ff')), ['x = AB'])
assert.deepEqual(parseNopProfile(fixed+'\nencoding=IBM500')(hex('c14a4f')), ['x = [!'])
assert.deepEqual(parseNopProfile(fixed+'\nencoding=IBM037')(hex('c14a4f')), ['x = ¢|'])
for (const invalid of [
  '', 'name=X\nformat=delimited\ncolumns=id', profile+'\nsignatureHex=41', profile+'\nscope=DOCUMENT',
  profile+'\nunknown=value', profile+'\nencoding=unknown', profile+'\nmultipart=true',
  profile+'\nseparator=\\u007c', profile+'\nseparator=', profile+'\n#'+'x'.repeat(65536),
  profile.replace('PAGE','INDEX'), profile.replace('id,batch','id,'), profile.replace('ACME:',''),
  profile.replace('signature=ACME:', 'signatureHex=abc'), profile.replace('id,batch','a,'.repeat(16)+'z'),
  fixed.replace('1:2','-1:2'), fixed.replace('1:2','1:0'), fixed.replace('1:2','1:2:bad'),
  fixed.replace('1:2','0:4097'), fixed.replace('1:2','65527:1'), fixed+'\n#'+'é'.repeat(32768),
  fixed.replace('signature=A','signature=🚂')+'\nencoding=IBM500'
]) assert.throws(() => parseNopProfile(invalid))
console.log('NOP profile signatures, scopes, byte offsets, encodings and privacy limits passed')
