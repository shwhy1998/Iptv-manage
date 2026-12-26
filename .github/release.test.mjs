import assert from 'node:assert/strict'
import { mkdtempSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import test from 'node:test'
import { main, manifest, releaseFiles } from './release.mjs'

function fixture(t, branch, options = {}) {
  const dir = mkdtempSync(join(tmpdir(), 'tvlab-test-'))
  t.after(() => rmSync(dir, { recursive: true, force: true }))
  const version = '1.2.3'
  const tag = 'refs/tags/v' + version
  const ref = 'refs/heads/' + branch
  const sha = 'a'.repeat(40)
  const source = 'b'.repeat(40)
  const pairs = releaseFiles(version)
  const assets = join(dir, 'release-assets')
  mkdirSync(assets)
  writeFileSync(join(dir, 'VERSION'), version)
  writeFileSync(join(dir, 'CHANGELOG.md'), '## v1.2.3\n\n### 修复\n\n- Test\n')
  for (const [name] of pairs) writeFileSync(join(assets, name), name)
  const release = { id: 1, draft: false, prerelease: true, assets: pairs.flat(),
    body: manifest(assets, pairs, source, true), ...options.release }
  const env = { GITHUB_REF: ref, GITHUB_SHA: sha, GITHUB_EVENT_NAME: options.event || 'push',
    GITHUB_OUTPUT: join(dir, 'output'), GITHUB_REPOSITORY: 'example/repo', RUNNER_TEMP: dir }
  const writes = []
  let lookups = 0
  function exec(tool, cmd, ...args) {
    const op = tool + ' ' + cmd
    if (op === 'gh api') {
      if (options.offline) throw Error('offline')
      if (options.absent) return ''
      if (++lookups > 1 && options.raced) release.prerelease = false
      return JSON.stringify(release)
    }
    if (op === 'git rev-parse') return source
    if (op === 'git diff') return options.changed ? 'public/app.js' : ''
    if (op === 'git ls-remote') return (options.stale ? source : sha) + '\t' + ref +
      (options.absent ? '' : '\n' + source + '\t' + tag)
    if (op === 'git merge-base') return ''
    if (op === 'gh release' && args[0] === 'download') {
      const dest = args[args.indexOf('--dir') + 1]
      for (const [name] of pairs) writeFileSync(join(dest, name), name)
      manifest(dest, pairs, source, true)
      if (options.corrupt) writeFileSync(join(dest, pairs[1][0]), 'corrupted')
      return
    }
    writes.push([op, ...args])
  }
  return { writes, call: mode => main(mode, exec, env, dir),
    output: () => readFileSync(env.GITHUB_OUTPUT, 'utf8') }
}

test('PR and existing stable versions do not request signing or publication', t => {
  for (const opts of [{ event: 'pull_request', offline: true }, { release: { prerelease: false } }]) {
    const f = fixture(t, 'dev', opts)
    f.call('plan')
    assert.match(f.output(), /publish=false/)
    assert.deepEqual(f.writes, [])
  }
})

for (const branch of ['dev', 'main']) {
  test(branch + ' leaves stable releases untouched regardless of differing source or assets', t => {
    const f = fixture(t, branch, { changed: true, release: { prerelease: false, assets: [] } })
    f.call(branch === 'dev' ? 'publish' : 'promote')
    assert.deepEqual(f.writes, [])
  })
}

for (const [name, options] of Object.entries({
  missing: { absent: true }, 'API failure': { offline: true }, 'source diff': { changed: true },
  'missing assets': { release: { assets: [] } }, 'bad checksum': { corrupt: true },
  'mixed builds': { release: { body: 'different' } }, draft: { release: { draft: true } },
  'branch moved': { stale: true }, 'became stable': { raced: true }
})) {
  test('main stops before any write on ' + name, t => {
    const f = fixture(t, 'main', options)
    assert.throws(() => f.call('promote'))
    assert.deepEqual(f.writes, [])
  })
}

test('main promotes matching artifacts with a single metadata edit', t => {
  const f = fixture(t, 'main')
  f.call('promote')
  assert.equal(f.writes.length, 1)
  assert.deepEqual(f.writes[0].slice(0, 4), ['gh release', 'edit', 'v1.2.3', '--prerelease=false'])
})

test('dev creates once, verifies identical reruns and leases updates to pre-releases', t => {
  const fresh = fixture(t, 'dev', { absent: true })
  fresh.call('plan')
  assert.match(fresh.output(), /publish=true/)
  fresh.call('publish')
  assert.equal(fresh.writes.length, 1)
  assert.ok(fresh.writes[0].includes('--prerelease'))
  const rerun = fixture(t, 'dev')
  rerun.call('publish')
  assert.deepEqual(rerun.writes, [])
  const updated = fixture(t, 'dev', { changed: true })
  updated.call('publish')
  assert.match(updated.writes[1].at(-1), /^--force-with-lease=refs\/tags\/v1\.2\.3:b{40}$/)
  const raced = fixture(t, 'dev', { changed: true, raced: true })
  assert.throws(() => raced.call('publish'))
  assert.deepEqual(raced.writes, [])
})
