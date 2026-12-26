import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { appendFileSync, mkdtempSync, readFileSync, writeFileSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const run = (bin, ...args) => execFileSync(bin, args, { encoding: 'utf8' }).trim()
const sha256 = bytes => createHash('sha256').update(bytes).digest('hex')

export function releaseFiles(version) {
  if (!/^\d+\.\d+\.\d+$/.test(version)) throw Error('Invalid VERSION')
  return [
    [`TVLab-${version}-fnOS.fpk`, `TVLab-v${version}-fnOS.fpk.sha256`],
    ['TVLab-TV.apk', `TVLab-v${version}-TV.apk.sha256`]
  ]
}

export function decision(branch, release, sameSource) {
  if (release?.draft) throw Error('Resolve draft release first')
  if (release && !release.prerelease) return 'skip'
  if (branch === 'main') {
    if (!release || !sameSource) throw Error('Expected matching pre-release')
    return 'promote'
  }
  if (branch !== 'dev') throw Error('Invalid publish branch')
  if (!release) return 'create'
  return sameSource ? 'verify' : 'update'
}

// Bind the two packages to the same build. A partial upload must not promote.
export function manifest(dir, pairs, sha, generate = false) {
  const hashes = pairs.map(([name, sidecar]) => {
    const bytes = readFileSync(join(dir, name))
    if (!bytes.length) throw Error(`Empty asset: ${name}`)
    const hash = sha256(bytes)
    const expected = `${hash}  ${name}`
    const path = join(dir, sidecar)
    if (generate) writeFileSync(path, expected + '\n')
    if (readFileSync(path, 'utf8').trimEnd() !== expected) throw Error(`Invalid checksum: ${name}`)
    return hash
  })
  return `<!-- tvlab-build ${sha} ${hashes.join(' ')} -->`
}

export function main(mode, exec = run, env = process.env, base = '.') {
  const { GITHUB_REF: ref, GITHUB_EVENT_NAME: event, GITHUB_SHA: sha, GITHUB_OUTPUT,
    GITHUB_REPOSITORY: repo, RUNNER_TEMP } = env
  const version = readFileSync(join(base, 'VERSION'), 'utf8').trim()
  const pairs = releaseFiles(version)
  const tag = 'v' + version
  const gh = (...args) => exec('gh', ...args)
  const git = (...args) => exec('git', ...args)
  const dev = ref === 'refs/heads/dev' && event !== 'pull_request'
  const promote = ref === 'refs/heads/main' && event !== 'pull_request'
  // Paginated lookup distinguishes a missing tag from a failed request.
  function lookup() {
    const json = gh('api', '--paginate', `repos/${repo}/releases?per_page=100`,
      '--jq', `.[] | select(.tag_name == "${tag}") | {id, draft, prerelease, body, assets: [.assets[].name]}`)
    return json ? JSON.parse(json) : null
  }

  if (mode === 'plan') {
    const publish = dev && decision('dev', lookup(), false) !== 'skip'
    appendFileSync(GITHUB_OUTPUT, `version=${version}\npublish=${publish}\n`)
    return
  }
  if (!(dev && mode === 'publish' || promote && mode === 'promote')) throw Error('Unexpected release ref')
  const release = lookup()
  if (release?.draft) throw Error('Resolve draft release first')
  if (release && !release.prerelease) {
    console.log(`${tag} is stable and will not be modified.`)
    return
  }
  const tagRef = 'refs/tags/' + tag
  const source = release ? git('rev-parse', tagRef + '^{commit}') : ''
  const sameSource = release && !git('diff', '--name-only', source, sha, '--',
    'VERSION', 'go.mod', 'go.sum', 'assets.go', 'cmd', 'internal', 'public', 'logo',
    'fnos', 'tvplayer', '.gitattributes', '.github', ':(exclude)fnos/README.md')
  const action = decision(dev ? 'dev' : 'main', release, sameSource)
  const files = pairs.flat()
  const title = 'TVLab ' + tag
  const temp = mkdtempSync(join(RUNNER_TEMP, 'release-'))
  const notes = join(temp, 'notes.md')
  const changelog = readFileSync(join(base, 'CHANGELOG.md'), 'utf8').split(/^## /m)
    .find(section => section.split(/\s/)[0] === tag)?.split('\n').slice(1).join('\n').trim()
    || git('log', '-10', '--no-merges', '--format=- %s (%h)')

  function guard() {
    const refs = new Map(git('ls-remote', '--refs', 'origin', ref, tagRef).split('\n')
      .map(line => line.split('\t').reverse()))
    if (refs.get(ref) !== sha || (refs.get(tagRef) || '') !== source) throw Error('Branch or tag moved')
    const current = lookup()
    if (release ? current?.id !== release.id || !current.prerelease || current.draft : current) {
      throw Error('Release changed')
    }
  }

  if (action === 'promote' || action === 'verify') {
    if (files.some(file => !release.assets.includes(file))) throw Error('Missing release asset')
    gh('release', 'download', tag, '--dir', temp, ...files.flatMap(file => ['-p', file]))
    const stamp = manifest(temp, pairs, source)
    if (!release.body?.includes(stamp)) throw Error('Packages do not match the recorded pre-release build')
    if (action === 'verify') return
    writeFileSync(notes, changelog + '\n')
    guard()
    gh('release', 'edit', tag, '--prerelease=false', '--latest', '--title', title, '--notes-file', notes)
    return
  }

  const stamp = manifest(join(base, 'release-assets'), pairs, sha, true)
  const paths = files.map(file => join(base, 'release-assets', file))
  const preTitle = title + '（预发布）'
  writeFileSync(notes, `> 预发布测试包（${sha.slice(0, 7)}）。真机验证通过后将原包转为正式版。\n\n${changelog}\n\n${stamp}\n`)
  guard()
  if (action === 'create') {
    gh('release', 'create', tag, ...paths, '--target', sha, '--title', preTitle, '--notes-file', notes, '--prerelease')
    return
  }

  // Only advance a pre-release tag to a descendant. Write the manifest last.
  git('merge-base', '--is-ancestor', source, sha)
  gh('release', 'upload', tag, ...paths, '--clobber')
  guard()
  git('push', 'origin', `${sha}:${tagRef}`, `--force-with-lease=${tagRef}:${source}`)
  gh('release', 'edit', tag, '--title', preTitle, '--notes-file', notes)
}

if (resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main(process.argv[2])
