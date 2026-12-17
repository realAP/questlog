package de.realap.questlog.push.internal;

import org.springframework.data.jpa.repository.JpaRepository;

/** Die Abos der Geräte. */
interface PushSubscriptionRepository extends JpaRepository<PushSubscriptionEntity, String> {}
