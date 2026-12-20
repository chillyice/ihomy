export const dolls = ['bear', 'bunny', 'cat', 'panda']
export const dollCount = (yarn) => Math.floor((yarn + 75) / 100)
export const nextGoal = (yarn) => 25 + dollCount(yarn) * 100
export const intensity = (combo) => Math.min(1, combo / 12)
export const easyLevel = (level) => level % 2 === 1
