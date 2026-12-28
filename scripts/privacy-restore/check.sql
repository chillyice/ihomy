-- Run only against two offline copies. The operator supplies a recent trusted reference
-- and a restored candidate, with original IDs from the same instance. No mutation.
SELECT 'account' AS category, COUNT(*) AS conflicts
FROM recovery_candidate.sys_user c
LEFT JOIN recovery_reference.sys_user r ON r.id=c.id AND r.deleted=0
WHERE c.deleted=0 AND (r.id IS NULL OR (c.status='ACTIVE' AND r.status<>'ACTIVE'))
UNION ALL
SELECT 'membership', COUNT(*)
FROM recovery_candidate.sys_user_role c
WHERE NOT EXISTS (SELECT 1 FROM recovery_reference.sys_user_role r
    WHERE r.user_id=c.user_id AND r.role_id=c.role_id AND
    (r.family_id=c.family_id OR (r.family_id IS NULL AND c.family_id IS NULL)))
UNION ALL
SELECT 'consent_or_guardian', COUNT(*)
FROM recovery_candidate.sys_store_case c
WHERE c.kind IN ('CONSENT','PRIVACY','GUARDIAN','VERIFIED') AND c.state IN ('ACTIVE','APPROVED','ADULT')
AND NOT EXISTS (SELECT 1 FROM recovery_reference.sys_store_case r
    WHERE r.kind=c.kind AND r.family_id=c.family_id AND r.actor_id=c.actor_id
    AND r.subject_id=c.subject_id AND r.object_id=c.object_id AND r.state=c.state AND r.note=c.note)
UNION ALL
SELECT 'health_consent', COUNT(*)
FROM recovery_candidate.sys_user_pref c
WHERE c.pref_key='health.consent' AND NOT EXISTS
    (SELECT 1 FROM recovery_reference.sys_user_pref r
     WHERE r.user_id=c.user_id AND r.pref_key=c.pref_key AND r.pref_value=c.pref_value)
UNION ALL
SELECT 'health_share', COUNT(*)
FROM recovery_candidate.family_health_share c
WHERE NOT EXISTS (SELECT 1 FROM recovery_reference.family_health_share r
    WHERE r.id=c.id AND r.owner_user_id=c.owner_user_id AND r.family_id=c.family_id AND r.expire_at=c.expire_at AND r.include_sensitive=c.include_sensitive AND r.snapshot=c.snapshot)
UNION ALL
SELECT 'photo', COUNT(*)
FROM recovery_candidate.content_photo c
WHERE NOT EXISTS (SELECT 1 FROM recovery_reference.content_photo r
    WHERE r.id=c.id AND r.author_id=c.author_id AND (r.album_id=c.album_id OR (r.album_id IS NULL AND c.album_id IS NULL)) AND r.family_id=c.family_id AND r.visibility=c.visibility AND r.deleted=c.deleted)
UNION ALL
SELECT 'pending_cleanup', COUNT(*)
FROM recovery_reference.sys_store_case r
WHERE (r.kind='DELETION' AND r.state IN ('PENDING','RETRY')) OR (r.kind='PURGE' AND r.state='PENDING')
UNION ALL
SELECT 'stale_cleanup', COUNT(*)
FROM recovery_candidate.sys_store_case c
WHERE (c.kind='DELETION' AND c.state IN ('PENDING','RETRY')) OR (c.kind='PURGE' AND c.state='PENDING')
UNION ALL
SELECT 'empty_reference', CASE WHEN COUNT(*)=0 THEN 1 ELSE 0 END
FROM recovery_reference.sys_user WHERE deleted=0
UNION ALL
SELECT 'empty_candidate', CASE WHEN COUNT(*)=0 THEN 1 ELSE 0 END
FROM recovery_candidate.sys_user WHERE deleted=0;
