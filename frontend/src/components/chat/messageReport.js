const reasons = ['ABUSE', 'SPAM', 'PRIVACY', 'HARM']

// Keep only the identifiers captured when the dialog opened. Never copy a chat payload.
export function reportTarget(message, user) {
  const values = [message?.id, message?.senderId, user?.id, user?.familyId]
  if (!values.every((id) => Number.isSafeInteger(id) && id > 0) || message.senderId === user.id) return null
  const channel = message.recipientId != null || message.dm ? 'DM' : 'ROOM'
  if (message.recipientId != null && message.recipientId !== user.id) return null
  return { message: message.id, sender: message.senderId, actor: user.id, family: user.familyId, channel }
}

export function reportNote(target, user, reason) {
  if (!target || user?.id !== target.actor || user?.familyId !== target.family || !reasons.includes(reason)) return null
  return [reason, target.channel, target.message, target.actor, target.family].join(':')
}
