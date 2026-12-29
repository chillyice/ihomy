import { readFileSync } from 'node:fs'
import { compileScript, parse } from 'vue/compiler-sfc'
import { it, expect } from 'vitest'

// This project's Vitest plugin substitutes empty SFCs. Parse the actual template.
it.each(['AiThread', 'AiWorkspace'])('compiles %s with its mobile bindings', (name) => {
  const src = readFileSync(new URL('./' + name + '.vue', import.meta.url), 'utf8')
  const { descriptor, errors } = parse(src, { filename: name + '.vue' })
  expect(errors).toEqual([])
  const compiled = compileScript(descriptor, { id: name, inlineTemplate: true })
  if (name === 'AiThread') {
    for (const action of ['openHistory', 'chooseIdea', 'send', 'voice', 'stop', 'recover', 'remove', 'edit'])
      expect(compiled.bindings[action]).toBeDefined()
    expect(compiled.content).toContain('8000')
    expect(compiled.content).toContain('新对话')
    expect(compiled.content).toContain('New')
  }
})
