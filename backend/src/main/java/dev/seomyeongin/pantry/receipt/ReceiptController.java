package dev.seomyeongin.pantry.receipt;

import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.household.HouseholdService;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.AddLineRequest;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.ConfirmResponse;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.LinePatch;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.ReceiptPatch;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.ReceiptResponse;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.ReceiptSummary;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.ReparseRequest;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.UploadResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/receipts")
public class ReceiptController {

    private final ReceiptService receipts;
    private final HouseholdService households;

    public ReceiptController(ReceiptService receipts, HouseholdService households) {
        this.receipts = receipts;
        this.households = households;
    }

    /** 202: 인식은 워커가 한다. 앱은 GET /api/jobs/{jobId}로 끝났는지 확인한다. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    UploadResponse upload(@AuthenticationPrincipal AppUserPrincipal me, @RequestParam("image") MultipartFile image,
                          @RequestParam(required = false) Long modelId) throws IOException {
        return receipts.upload(me.id(), household(me), image.getBytes(), modelId);
    }

    @GetMapping
    List<ReceiptSummary> list(@AuthenticationPrincipal AppUserPrincipal me) {
        return receipts.list(household(me));
    }

    @GetMapping("/{id}")
    ReceiptResponse get(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id) {
        return receipts.get(household(me), id);
    }

    @PatchMapping("/{id}")
    ReceiptResponse edit(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                         @Valid @RequestBody ReceiptPatch req) {
        return receipts.edit(household(me), id, req);
    }

    @PatchMapping("/{id}/lines/{lineId}")
    ReceiptResponse editLine(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                             @PathVariable Long lineId, @Valid @RequestBody LinePatch req) {
        return receipts.editLine(household(me), id, lineId, req);
    }

    @PostMapping("/{id}/lines")
    @ResponseStatus(HttpStatus.CREATED)
    ReceiptResponse addLine(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                            @Valid @RequestBody AddLineRequest req) {
        return receipts.addLine(household(me), id, req);
    }

    @DeleteMapping("/{id}/lines/{lineId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteLine(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id, @PathVariable Long lineId) {
        receipts.deleteLine(household(me), id, lineId);
    }

    @PostMapping("/{id}/confirm")
    ConfirmResponse confirm(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id) {
        return receipts.confirm(me.id(), household(me), id);
    }

    @PostMapping("/{id}/reparse")
    @ResponseStatus(HttpStatus.ACCEPTED)
    UploadResponse reparse(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                           @RequestBody(required = false) ReparseRequest req) {
        return receipts.reparse(me.id(), household(me), id, req == null ? null : req.modelId());
    }

    /** 확정된 영수증을 여러 모델로 다시 읽어 비교. 202 [{modelId, model, jobId}] */
    @PostMapping("/{id}/compare")
    @ResponseStatus(HttpStatus.ACCEPTED)
    List<ReceiptDtos.CompareStarted> compare(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                                             @Valid @RequestBody ReceiptDtos.CompareRequest req) {
        return receipts.compare(me.id(), household(me), id, req.modelIds());
    }

    @GetMapping("/{id}/compare")
    ReceiptDtos.CompareResponse compareResults(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id) {
        return receipts.compareResults(household(me), id);
    }

    private Long household(AppUserPrincipal me) {
        return households.requireHouseholdId(me.id());
    }
}
