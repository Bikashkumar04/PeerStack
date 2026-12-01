package com.peerstack.connection;

import com.peerstack.identity.User;
import com.peerstack.identity.UserRepository;
import com.peerstack.profile.Profile;
import com.peerstack.profile.ProfileRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.peerstack.connection.Connection.Status.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
public class ConnectionService {
    public enum View { INCOMING, OUTGOING, ACCEPTED }
    public enum Decision { ACCEPT, DECLINE }
    public record Entry(UUID id, Profile.Card member, Instant updatedAt) {}
    public record Result(List<Entry> items, boolean hasMore) {}

    private final ConnectionRepository connections;
    private final UserRepository users;
    private final ProfileRepository profiles;

    ConnectionService(ConnectionRepository connections, UserRepository users, ProfileRepository profiles) {
        this.connections = connections;
        this.users = users;
        this.profiles = profiles;
    }

    @Transactional(readOnly = true)
    public Result list(UUID actor, View view, int page) {
        requireVerified(actor);
        if (page < 0 || page > Integer.MAX_VALUE / 20) {
            throw new ResponseStatusException(BAD_REQUEST, "Invalid page number.");
        }
        var pagination = PageRequest.of(page, 20, Sort.by(Sort.Direction.DESC, "updatedAt", "id"));
        var slice = switch (view) {
            case INCOMING -> connections.findByRecipientIdAndStatus(actor, PENDING, pagination);
            case OUTGOING -> connections.findByRequesterIdAndStatus(actor, PENDING, pagination);
            case ACCEPTED -> connections.findForMember(actor, ACCEPTED, pagination);
        };
        var otherIds = slice.stream().map(connection -> connection.otherMember(actor)).toList();
        var cards = profiles.findAllById(otherIds).stream().map(Profile::card)
                .collect(Collectors.toMap(Profile.Card::userId, Function.identity()));
        return new Result(slice.stream().map(connection -> {
            UUID other = connection.otherMember(actor);
            var card = cards.getOrDefault(other, new Profile.Card(other, "PeerStack member", "", null));
            return new Entry(connection.id(), card, connection.updatedAt());
        }).toList(), slice.hasNext());
    }

    @Transactional(readOnly = true)
    public Profile.Card preview(UUID actor, UUID recipient) {
        requireVerified(actor);
        rejectSelf(actor, recipient);
        users.findById(recipient).filter(User::isEmailVerified).orElseThrow(ConnectionService::memberUnavailable);
        return namedProfile(recipient);
    }

    @Transactional
    public Entry send(UUID actor, UUID recipient) {
        requireVerified(actor);
        rejectSelf(actor, recipient);

        // Lock both accounts in the same order so simultaneous requests share one pair.
        boolean actorFirst = actor.compareTo(recipient) < 0;
        User first = lockMember(actorFirst ? actor : recipient);
        User second = lockMember(actorFirst ? recipient : actor);
        User recipientUser = actorFirst ? second : first;
        if (!recipientUser.isEmailVerified()) throw memberUnavailable();
        Profile.Card card = namedProfile(recipient);
        if (profiles.findById(actor).map(Profile::card).filter(profile -> !profile.displayName().isBlank()).isEmpty()) {
            throw new ResponseStatusException(CONFLICT, "Save your display name before sending a request.");
        }

        var existing = connections.lockPair(actor, recipient);
        if (existing.isEmpty()) {
            var request = connections.save(new Connection(actor, recipient));
            return new Entry(request.id(), card, request.updatedAt());
        }

        Connection request = existing.get();
        if (request.status() == DECLINED && request.recipientId().equals(actor)) {
            connections.delete(request);
            connections.flush();
            request = connections.save(new Connection(actor, recipient));
        } else if (request.status() == PENDING && request.requesterId().equals(actor)) {
            return new Entry(request.id(), card, request.updatedAt());
        } else {
            String message = switch (request.status()) {
                case PENDING -> "This member already sent you a request. Check Incoming.";
                case ACCEPTED -> "You are already connected.";
                case DECLINED -> "A new request is unavailable for this member.";
            };
            throw new ResponseStatusException(CONFLICT, message);
        }
        return new Entry(request.id(), card, request.updatedAt());
    }

    @Transactional
    public void respond(UUID actor, UUID id, Decision decision) {
        requireVerified(actor);
        Connection request = findForMember(actor, id);
        if (!request.recipientId().equals(actor)) {
            throw new ResponseStatusException(FORBIDDEN, "Only the recipient can respond.");
        }
        var desired = decision == Decision.ACCEPT ? ACCEPTED : DECLINED;
        if (request.status() == desired) return;
        requirePending(request);
        request.respond(desired);
    }

    @Transactional
    public void withdraw(UUID actor, UUID id) {
        requireVerified(actor);
        Connection request = findForMember(actor, id);
        if (!request.requesterId().equals(actor)) {
            throw new ResponseStatusException(FORBIDDEN, "Only the sender can withdraw this request.");
        }
        requirePending(request);
        connections.delete(request);
    }

    private Connection findForMember(UUID actor, UUID id) {
        return connections.lockForMember(id, actor)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Request not found."));
    }

    private void requirePending(Connection request) {
        if (request.status() != PENDING) {
            throw new ResponseStatusException(CONFLICT, "This request has already been answered.");
        }
    }

    private User lockMember(UUID id) {
        return users.lockById(id).orElseThrow(ConnectionService::memberUnavailable);
    }

    private Profile.Card namedProfile(UUID userId) {
        return profiles.findById(userId).map(Profile::card)
                .filter(card -> !card.displayName().isBlank()).orElseThrow(ConnectionService::memberUnavailable);
    }

    private void requireVerified(UUID actor) {
        if (users.findById(actor).filter(User::isEmailVerified).isEmpty()) {
            throw new ResponseStatusException(FORBIDDEN, "Verify your email to use connections.");
        }
    }

    private void rejectSelf(UUID actor, UUID recipient) {
        if (actor.equals(recipient)) {
            throw new ResponseStatusException(BAD_REQUEST, "You cannot connect with yourself.");
        }
    }

    private static ResponseStatusException memberUnavailable() {
        return new ResponseStatusException(NOT_FOUND, "This member is unavailable.");
    }
}
