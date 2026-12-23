package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ProposalDeleteRequest(@Schema(description = "지울 제안서 id", example = "[12, 13]") @NotEmpty @Size(max = 10) List<Long> ids) {
}
