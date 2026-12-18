package cloud.cholewa.sweatdeadline.garmin.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The owner's social profile ({@code /userprofile-service/socialProfile}); only the numeric profile id is read. It
 * is compared with a challenge player's {@code userProfileId}; no other id is assumed to be equal to it.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GarminProfile(Long profileId) {

    /**
     * The id that identifies the owner among a challenge's players; {@code null} when Garmin sent none.
     */
    public Long ownerId() {
        return profileId;
    }
}
