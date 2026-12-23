import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { chmod, copyFile, mkdir, mkdtemp, open, readFile, readdir, rm, writeFile } from 'node:fs/promises';
import { basename, join, resolve } from 'node:path';
import { tmpdir } from 'node:os';
import { fileURLToPath } from 'node:url';
import { gunzipSync, gzipSync } from 'node:zlib';

const root = fileURLToPath(new URL('../', import.meta.url));
const version = process.argv[2] ?? '1.0.0';
if (!/^\d+\.\d+\.\d+$/.test(version)) throw new Error('Expected a version such as 1.0.0');
const fnpack = process.env.FNPACK || 'fnpack';
const output = resolve(process.env.TVLAB_DIST || join(root, 'dist'));
const binaries = resolve(process.env.TVLAB_BINARIES || join(root, 'target', 'fnos'));
const executables = [['tvlab-server-x86_64', 62], ['tvlab-server-aarch64', 183]];

function run(command, args, cwd) {
  const result = spawnSync(command, args, { cwd, stdio: 'inherit' });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error(`${basename(command)} failed with exit code ${result.status}`);
}

function parseTar(buf) {
  const entries = [];
  let off = 0;
  while (off + 512 <= buf.length) {
    const hdr = Buffer.from(buf.subarray(off, off + 512));
    if (hdr.every(b => b === 0)) break;
    const name = hdr.subarray(0, 100).toString('utf8').replace(/\0.*/, '');
    const prefix = hdr.subarray(345, 500).toString('utf8').replace(/\0.*/, '');
    const fullName = prefix ? `${prefix}/${name}` : name;
    const size = parseInt(hdr.subarray(124, 136).toString('utf8').replace(/\0.*/, '').trim() || '0', 8);
    const type = String.fromCharCode(hdr[156]);
    const data = Buffer.from(buf.subarray(off + 512, off + 512 + size));
    entries.push({ hdr, name: fullName, type, data });
    off += 512 + Math.ceil(size / 512) * 512;
  }
  return entries;
}

function writeTar(entries) {
  const chunks = [];
  for (const entry of entries) {
    const hdr = Buffer.from(entry.hdr);
    hdr.write(entry.mode.toString(8).padStart(7, '0') + '\0', 100, 8, 'ascii');
    hdr.write(entry.data.length.toString(8).padStart(11, '0') + '\0', 124, 12, 'ascii');
    hdr.fill(0x20, 148, 156);
    let sum = 0;
    for (let i = 0; i < 512; i++) sum += hdr[i];
    hdr.write(sum.toString(8).padStart(6, '0') + '\0 ', 148, 8, 'ascii');
    chunks.push(hdr);
    if (entry.data.length > 0) {
      chunks.push(entry.data);
      const pad = (512 - (entry.data.length % 512)) % 512;
      if (pad > 0) chunks.push(Buffer.alloc(pad));
    }
  }
  chunks.push(Buffer.alloc(1024));
  return Buffer.concat(chunks);
}

async function normalizeFpkPosix(fpkPath) {
  const raw = await readFile(fpkPath);
  const outerEntries = parseTar(gunzipSync(raw));
  const execSet = new Set(executables.map(([n]) => n));
  let newAppMd5 = '';

  for (const entry of outerEntries) {
    const clean = entry.name.replace(/^\.\//, '');
    if (entry.type === '5') {
      entry.mode = 0o755;
      continue;
    }
    if (clean === 'app.tgz') {
      const innerEntries = parseTar(gunzipSync(entry.data));
      for (const inner of innerEntries) {
        const innerClean = inner.name.replace(/^\.\//, '');
        if (inner.type === '5' || execSet.has(innerClean)) {
          inner.mode = 0o755;
        } else {
          inner.mode = 0o644;
        }
      }
      entry.data = gzipSync(writeTar(innerEntries), { level: 9 });
      newAppMd5 = createHash('md5').update(entry.data).digest('hex');
      entry.mode = 0o644;
    } else if (clean.startsWith('cmd/')) {
      entry.data = Buffer.from(entry.data.toString('utf8').replace(/\r\n/g, '\n'), 'utf8');
      entry.mode = 0o755;
    } else {
      entry.mode = 0o644;
    }
  }

  for (const entry of outerEntries) {
    const clean = entry.name.replace(/^\.\//, '');
    if (clean === 'manifest') {
      let text = entry.data.toString('utf8').replace(/\r\n/g, '\n');
      if (newAppMd5) {
        if (/^checksum\s*=/m.test(text)) {
          text = text.replace(/^(checksum\s*=\s*)[0-9a-fA-F]+$/m, `$1${newAppMd5}`);
        } else {
          text = text.trimEnd() + `\nchecksum              = ${newAppMd5}\n`;
        }
      }
      entry.data = Buffer.from(text, 'utf8');
      entry.mode = 0o644;
    }
  }

  await writeFile(fpkPath, gzipSync(writeTar(outerEntries), { level: 9 }));
}

async function removeJunkFiles(dir) {
  for (const item of await readdir(dir, { withFileTypes: true })) {
    const p = join(dir, item.name);
    if (item.isDirectory()) {
      await removeJunkFiles(p);
    } else if (item.name === '.DS_Store') {
      await rm(p, { force: true });
    }
  }
}

for (const [name, machine] of executables) {
  const file = await open(join(binaries, name), 'r');
  try {
    const header = Buffer.alloc(20);
    const { bytesRead } = await file.read(header);
    if (bytesRead !== header.length || header.subarray(0, 6).toString('hex') !== '7f454c460201' ||
        header.readUInt16LE(18) !== machine) {
      throw new Error(`${name} is not a Linux ELF executable for the expected architecture`);
    }
  } finally {
    await file.close();
  }
}

const stage = await mkdtemp(join(tmpdir(), 'tvlab-fpk-'));
try {
  run(fnpack, ['create', 'tvlab'], stage);
  const pkg = join(stage, 'tvlab');
  await removeJunkFiles(pkg);
  const app = join(pkg, 'app');
  await mkdir(join(pkg, 'wizard'), { recursive: true });
  const copy = (source, target) => copyFile(join(root, 'fnos', source), join(pkg, target));
  const copyLF = async (source, target) => {
    const text = await readFile(join(root, 'fnos', source), 'utf8');
    await writeFile(join(pkg, target), text.replace(/\r\n/g, '\n'), 'utf8');
  };
  const manifest = await readFile(join(root, 'fnos', 'manifest'), 'utf8');
  await writeFile(join(pkg, 'manifest'), manifest.replace(/\r\n/g, '\n').replace(/^version=.*$/m, 'version=' + version));
  await Promise.all([
    copyLF('main', 'cmd/main'),
    copyLF('install_callback', 'cmd/install_callback'),
    copyLF('config_callback', 'cmd/config_callback'),
    copyLF('wizard/install', 'wizard/install'),
    copyLF('wizard/config', 'wizard/config'),
    copyLF('privilege.json', 'config/privilege'),
    copyLF('resource.json', 'config/resource'),
    copyLF('ui-config.json', 'app/ui/config'),
    copy('icon-64.png', 'ICON.PNG'),
    copy('icon-256.png', 'ICON_256.PNG'),
    copy('icon-64.png', 'app/ui/images/icon_64.png'),
    copy('icon-256.png', 'app/ui/images/icon_256.png')
  ]);
  for (const script of await readdir(join(pkg, 'cmd'))) await chmod(join(pkg, 'cmd', script), 0o755);
  for (const [name] of executables) {
    await copyFile(join(binaries, name), join(app, name));
    await chmod(join(app, name), 0o755);
  }

  run(fnpack, ['build'], pkg);
  const packages = (await readdir(pkg)).filter(name => name.endsWith('.fpk'));
  if (packages.length !== 1) throw new Error('Expected one FPK from fnpack');
  await mkdir(output, { recursive: true });
  const target = join(output, `TVLab-${version}-fnOS.fpk`);
  await copyFile(join(pkg, packages[0]), target);
  await normalizeFpkPosix(target);
  console.log(target);
} finally {
  await rm(stage, { recursive: true, force: true });
}
