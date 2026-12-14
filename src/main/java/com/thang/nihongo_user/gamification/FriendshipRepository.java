package com.thang.nihongo_user.gamification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface FriendshipRepository extends JpaRepository<Friendship, Long> {
    @Query("select f from Friendship f where f.requester = :userId or f.addressee = :userId order by f.createdAt desc")
    List<Friendship> involving(String userId);

    @Query("select f from Friendship f where (f.requester = :a and f.addressee = :b) or (f.requester = :b and f.addressee = :a)")
    Optional<Friendship> between(String a, String b);

    @Query("select count(f) from Friendship f where (f.requester = :userId or f.addressee = :userId) and f.status = 'ACCEPTED'")
    long countFriends(String userId);
}
