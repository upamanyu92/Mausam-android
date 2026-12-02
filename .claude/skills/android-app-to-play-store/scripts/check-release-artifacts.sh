#!/usr/bin/env bash
# Checks release files (.apk or .aab) before they go anywhere public.
#   1. lists what is bundled as assets and flags file names that should never ship (keystores, .env, keys)
#   2. scans the code and text assets for strings that look like secrets
#   3. prints the signing certificate's SHA-1 and SHA-256 (compare the SHA-1 with the Play Console)
# Usage: check-release-artifacts.sh app-release.aab app-release.apk [...]
# Exit status 1 if anything suspicious is found. Needs unzip, strings, keytool (JDK) and python3.
set -u
status=0
SECRET_RE='nvapi-[A-Za-z0-9_-]{20,}|AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{35}|sk-[A-Za-z0-9]{32,}|ghp_[A-Za-z0-9]{36}|github_pat_[A-Za-z0-9_]{40,}|xox[baprs]-[A-Za-z0-9-]{10,}|-----BEGIN [A-Z ]*PRIVATE KEY-----'
NAME_RE='(\.jks|\.keystore|\.p12|\.pfx|\.pem|\.env|id_rsa|google-services\.json|service[-_]account.*\.json|secrets?\.(txt|json|properties)|credentials?\.(txt|json)|api[_-]?key.*\.(txt|json)|keystore\.properties)$'

apk_fingerprints() {
python3 - "$1" <<'PY'
import hashlib, struct, sys
d = open(sys.argv[1], 'rb').read()
eocd = d.rfind(b'PK\x05\x06')
cd = struct.unpack('<I', d[eocd + 16:eocd + 20])[0]
if d[cd - 16:cd] != b'APK Sig Block 42':
    print('  no APK v2/v3 signing block (unsigned, or v1-only)'); sys.exit(0)
size = struct.unpack('<Q', d[cd - 24:cd - 16])[0]
block = d[cd - size - 8 + 8:cd - 24]; pos = 0; pairs = {}
while pos < len(block):
    n = struct.unpack('<Q', block[pos:pos + 8])[0]; pid = struct.unpack('<I', block[pos + 8:pos + 12])[0]
    pairs[pid] = block[pos + 12:pos + 8 + n]; pos += 8 + n
u32 = lambda b, o: struct.unpack('<I', b[o:o + 4])[0]
found = False
for pid, name in ((0x7109871a, 'v2'), (0xf05368c0, 'v3')):
    if pid not in pairs: continue
    v = pairs[pid]; o = 8; sl = u32(v, o); o += 4; signed = v[o:o + sl]
    co = 4 + u32(signed, 0) + 4; cert = signed[co + 4:co + 4 + u32(signed, co)]
    fmt = lambda h: ':'.join(h[i:i + 2] for i in range(0, len(h), 2)).upper()
    print('  %s signer  SHA-1   %s' % (name, fmt(hashlib.sha1(cert).hexdigest())))
    print('  %s signer  SHA-256 %s' % (name, fmt(hashlib.sha256(cert).hexdigest()))); found = True
    break
if not found: print('  no v2/v3 signature found')
PY
}

for f in "$@"; do
  echo "== $f"
  if [ ! -f "$f" ]; then echo "  missing file"; status=1; continue; fi
  echo "  size: $(du -h "$f" | cut -f1)"
  bad=$(unzip -Z1 "$f" 2>/dev/null | grep -i -E "$NAME_RE" || true)
  if [ -n "$bad" ]; then echo "  SUSPICIOUS FILE NAMES:"; echo "$bad" | sed 's/^/    /'; status=1; else echo "  file names: nothing that looks like a key or credential"; fi
  echo "  assets:"; unzip -Z1 "$f" 2>/dev/null | grep -E '(^|/)assets/' | sed 's/^/    /' | head -20
  hits=$( { unzip -p "$f" 'classes*.dex' '*/dex/*.dex' 2>/dev/null | strings; unzip -p "$f" 'assets/*.txt' 'assets/*.json' '*/assets/*.txt' '*/assets/*.json' 'res/raw/*' 2>/dev/null | strings; } | grep -E -o "$SECRET_RE" | sort -u | sed 's/\(.\{6\}\).*/\1…(redacted)/' )
  if [ -n "$hits" ]; then echo "  SECRET-LIKE STRINGS (first characters only):"; echo "$hits" | sed 's/^/    /'; status=1; else echo "  strings: no secret-like patterns in code or text assets"; fi
  echo "  signing certificate:"
  case "$f" in
    *.aab) keytool -printcert -jarfile "$f" 2>/dev/null | grep -E 'SHA1:|SHA256:' | sed 's/^[ \t]*/  /' | sed 's/SHA1:/SHA-1  /; s/SHA256:/SHA-256/'; \
           [ "${PIPESTATUS[0]}" = 0 ] || echo "  (could not read a signature: unsigned?)";;
    *) apk_fingerprints "$f";;
  esac
done
[ "$status" = 0 ] && echo "RESULT: clean" || echo "RESULT: needs attention"
exit $status
