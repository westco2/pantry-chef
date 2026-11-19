package dev.seomyeongin.pantry.receipt;

import dev.seomyeongin.pantry.ai.AiModel;
import dev.seomyeongin.pantry.ai.AiModelRepository;
import dev.seomyeongin.pantry.ai.AiTask;
import dev.seomyeongin.pantry.ai.ModelResolver;
import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.IngredientAlias;
import dev.seomyeongin.pantry.ingredient.IngredientService;
import dev.seomyeongin.pantry.ingredient.Unit;
import dev.seomyeongin.pantry.job.AiJob;
import dev.seomyeongin.pantry.job.AiJobQueue;
import dev.seomyeongin.pantry.job.AiJobRepository;
import dev.seomyeongin.pantry.pantry.PantryService;
import dev.seomyeongin.pantry.shopping.ShoppingService;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.AddLineRequest;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.ConfirmResponse;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.LinePatch;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.LineResponse;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.ReceiptPatch;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.ReceiptResponse;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.ReceiptSummary;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.Suggestion;
import dev.seomyeongin.pantry.receipt.ReceiptDtos.UploadResponse;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Service
public class ReceiptService {

    private final ReceiptRepository receipts;
    private final ReceiptImageStore images;
    private final AiJobQueue queue;
    private final AiJobRepository jobs;
    private final ModelResolver modelResolver;
    private final AiModelRepository models;
    private final IngredientService ingredients;
    private final PantryService pantry;
    private final ShoppingService shopping;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final Clock clock;

    public ReceiptService(ReceiptRepository receipts, ReceiptImageStore images, AiJobQueue queue,
                          AiJobRepository jobs, ModelResolver modelResolver, AiModelRepository models,
                          IngredientService ingredients, PantryService pantry, ShoppingService shopping,
                          TransactionTemplate tx,
                          ObjectMapper json, Clock clock) {
        this.receipts = receipts;
        this.images = images;
        this.queue = queue;
        this.jobs = jobs;
        this.modelResolver = modelResolver;
        this.models = models;
        this.ingredients = ingredients;
        this.pantry = pantry;
        this.shopping = shopping;
        this.tx = tx;
        this.json = json;
        this.clock = clock;
    }

    /** 사진을 저장하고 인식 작업을 큐에 넣는다. 인식은 워커가 따로 한다. */
    public UploadResponse upload(Long userId, Long householdId, byte[] image, Long modelId) {
        AiModel model = modelResolver.resolve(householdId, AiTask.RECEIPT_PARSE, modelId);
        String path = images.save(householdId, image);
        try {
            return tx.execute(s -> {
                Receipt receipt = receipts.save(new Receipt(householdId, userId, path, model.getId(), clock.instant()));
                AiJob job = queue.enqueue(householdId, userId, AiJob.Type.RECEIPT_PARSE, model.getId(),
                        ReceiptPrompt.VERSION, ReceiptParseHandler.payload(json, receipt.getId()));
                receipt.attachJob(job.getId());
                return new UploadResponse(receipt.getId(), job.getId());
            });
        } catch (RuntimeException e) {
            images.deleteQuietly(path);
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public List<ReceiptSummary> list(Long householdId) {
        return receipts.findTop50ByHouseholdIdOrderByCreatedAtDesc(householdId).stream()
                .map(r -> new ReceiptSummary(r.getId(), r.getStatus(), r.getStoreName(), r.getPurchasedAt(),
                        r.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ReceiptResponse get(Long householdId, Long receiptId) {
        return toResponse(find(householdId, receiptId));
    }

    @Transactional
    public ReceiptResponse edit(Long householdId, Long receiptId, ReceiptPatch req) {
        Receipt receipt = find(householdId, receiptId);
        receipt.edit(req.purchasedAt(), req.storeName());
        return toResponse(receipt);
    }

    @Transactional
    public ReceiptResponse editLine(Long householdId, Long receiptId, Long lineId, LinePatch req) {
        Receipt receipt = find(householdId, receiptId);
        receipt.requireEditable();
        ReceiptLine line = findLine(receipt, lineId);
        boolean ingredientChanged = req.ingredientId() != null && !req.ingredientId().equals(line.getIngredientId());
        if (ingredientChanged) {
            Ingredient ing = ingredients.get(req.ingredientId());
            line.changeIngredient(ing.getId(),
                    req.expiresAt() != null ? req.expiresAt() : defaultExpiry(receipt, ing));
        } else if (req.expiresAt() != null) {
            line.changeExpiresAt(req.expiresAt());
        }
        line.changeQty(req.qty(), req.unit());
        if (req.excluded() != null) line.setExcluded(req.excluded());
        return toResponse(receipt);
    }

    @Transactional
    public ReceiptResponse addLine(Long householdId, Long receiptId, AddLineRequest req) {
        Receipt receipt = find(householdId, receiptId);
        receipt.requireEditable();
        Ingredient ing = ingredients.get(req.ingredientId());
        LocalDate expiresAt = req.expiresAt() != null ? req.expiresAt() : defaultExpiry(receipt, ing);
        receipt.addLine(ReceiptLine.userAdded(receipt.nextLineNo(), ing.getId(), req.qty(), req.unit(), expiresAt));
        return toResponse(receipt);
    }

    /** 직접 추가한 줄만 지운다. AI가 읽은 줄은 정확도 측정에 쓰므로 지우지 않고 "빼기"(excluded)로. */
    @Transactional
    public void deleteLine(Long householdId, Long receiptId, Long lineId) {
        Receipt receipt = find(householdId, receiptId);
        receipt.requireEditable();
        ReceiptLine line = findLine(receipt, lineId);
        if (!line.isUserAdded()) {
            throw ApiException.badRequest("LINE_NOT_DELETABLE", "영수증에서 읽은 줄은 지우지 말고 빼기로 표시해 주세요");
        }
        receipt.getLines().remove(line);
    }

    /**
     * 확정: 빼지 않은 줄마다 냉장고 묶음을 만든다. AI가 붙인 이름이 사전에 없었는데 사용자가 재료를 골라 줬다면
     * 그 이름을 별칭으로 저장해 다음 영수증부터는 바로 연결되게 한다.
     * 두 사람이 동시에 확정하면 영수증 version 충돌로 한쪽만 성공한다 (묶음도 한 번만 생김).
     */
    @Transactional
    public ConfirmResponse confirm(Long userId, Long householdId, Long receiptId) {
        Receipt receipt = find(householdId, receiptId);
        receipt.requireEditable();
        List<ReceiptLine> lines = receipt.getLines();
        Map<Long, Ingredient> ings = ingredients.getAll(lines.stream().map(ReceiptLine::getIngredientId)
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        LocalDate purchasedAt = purchasedAt(receipt);

        List<Integer> broken = lines.stream()
                .filter(l -> !problems(l, ings.get(l.getIngredientId()), purchasedAt).isEmpty())
                .map(ReceiptLine::getLineNo).toList();
        if (!broken.isEmpty()) {
            throw ApiException.badRequest("RECEIPT_HAS_PROBLEMS", "확인이 필요한 줄이 있어요: "
                    + broken.stream().map(String::valueOf).collect(Collectors.joining(", ")) + "번");
        }

        int lots = 0;
        int edited = 0;
        List<String> learned = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ReceiptLine line : lines) {
            if (line.markEdited()) edited++;
            if (line.isExcluded()) continue;
            Ingredient ing = ings.get(line.getIngredientId());
            BigDecimal baseQty = Unit.from(line.getUnit()).toBase(line.getQty(), ing.getUnitType());
            pantry.addFromReceipt(userId, householdId, ing, baseQty, purchasedAt, line.getExpiresAt(), line.getId());
            lots++;
            String aiName = line.getAiName();
            if (aiName != null && !ing.getId().equals(line.getAiIngredientId()) && seen.add(aiName)
                    && ingredients.findByName(aiName).isEmpty()) {
                ingredients.addAlias(ing.getId(), aiName, IngredientAlias.Source.USER);
                learned.add(aiName + " → " + ing.getCanonicalName());
            }
        }
        // 장보기 목록에서 산 재료는 체크
        int shoppingChecked = shopping.checkBought(householdId, lines.stream().filter(l -> !l.isExcluded())
                .map(ReceiptLine::getIngredientId).collect(Collectors.toSet()));
        receipt.confirm(clock.instant());
        receipts.flush(); // version 충돌을 여기서 드러낸다
        return new ConfirmResponse(receipt.getId(), lots, edited, lines.size(), learned, shoppingChecked);
    }

    /** 다른 모델(또는 같은 모델)로 다시 인식. 고친 내용은 사라진다. */
    @Transactional
    public ReceiptDtos.UploadResponse reparse(Long userId, Long householdId, Long receiptId, Long modelId) {
        Receipt receipt = find(householdId, receiptId);
        requireImage(receipt);
        AiModel model = modelResolver.resolve(householdId, AiTask.RECEIPT_PARSE, modelId);
        receipt.resetForReparse(model.getId());
        AiJob job = queue.enqueue(householdId, userId, AiJob.Type.RECEIPT_PARSE, model.getId(),
                ReceiptPrompt.VERSION, ReceiptParseHandler.payload(json, receipt.getId()));
        receipt.attachJob(job.getId());
        receipts.flush();
        return new UploadResponse(receipt.getId(), job.getId());
    }

    /**
     * 모델 비교 시작. 확정된 영수증만 (사용자가 확인한 최종값이 정답). 모델마다 작업 하나.
     * 공정하게 비교하려면 처음 인식한 모델도 다시 돌린다 (그사이 배운 별칭이 모든 모델에 똑같이 적용되도록).
     */
    @Transactional
    public List<ReceiptDtos.CompareStarted> compare(Long userId, Long householdId, Long receiptId, List<Long> modelIds) {
        Receipt receipt = find(householdId, receiptId);
        if (receipt.getStatus() != Receipt.Status.CONFIRMED) {
            throw ApiException.conflict("RECEIPT_NOT_CONFIRMED", "냉장고에 넣은(확정한) 영수증만 비교할 수 있어요");
        }
        requireImage(receipt);
        return modelIds.stream().distinct().map(id -> {
            AiModel model = modelResolver.resolve(householdId, AiTask.RECEIPT_PARSE, id);
            AiJob job = queue.enqueue(householdId, userId, AiJob.Type.RECEIPT_COMPARE, model.getId(),
                    ReceiptPrompt.VERSION, ReceiptParseHandler.payload(json, receipt.getId()));
            return new ReceiptDtos.CompareStarted(model.getId(), model.getName(), job.getId());
        }).toList();
    }

    @Transactional(readOnly = true)
    public ReceiptDtos.CompareResponse compareResults(Long householdId, Long receiptId) {
        Receipt receipt = find(householdId, receiptId);
        List<ReceiptLine> truthLines = receipt.getLines().stream().filter(l -> !l.isUserAdded() && !l.isExcluded()).toList();
        List<CompareScorer.Truth> truth = truthLines.stream()
                .map(l -> new CompareScorer.Truth(l.getRawName(), l.getIngredientId(), l.getQty(), l.getUnit())).toList();
        Map<Long, Ingredient> ings = ingredients.getAll(truthLines.stream().map(ReceiptLine::getIngredientId)
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        Map<Long, String> modelNames = models.findAll().stream().collect(Collectors.toMap(AiModel::getId, AiModel::getName));

        ReceiptDtos.Baseline baseline = null;
        if (receipt.getStatus() == Receipt.Status.CONFIRMED) {
            int unedited = (int) truthLines.stream().filter(l -> Boolean.FALSE.equals(l.getEditedFlag())).count();
            baseline = new ReceiptDtos.Baseline(modelNames.get(receipt.getModelId()), receipt.getParseMs(), truth.size(),
                    unedited, truth.isEmpty() ? 0 : Math.round(1000.0 * unedited / truth.size()) / 1000.0);
        }
        List<ReceiptDtos.CompareResult> results = jobs.findCompareJobs(householdId, receiptId).stream().map(job -> {
            CompareScorer.Score s = null;
            if (job.getStatus() == AiJob.Status.DONE && job.getResult() != null) {
                List<CompareScorer.Guess> guesses = new ArrayList<>();
                json.readTree(job.getResult()).get("lines").forEach(n -> guesses.add(new CompareScorer.Guess(
                        n.get("rawName").asString(), n.get("isIngredient").asBoolean(),
                        n.get("ingredientId").isNull() ? null : n.get("ingredientId").asLong(),
                        n.get("qty").isNull() ? null : n.get("qty").decimalValue(),
                        n.get("unit").isNull() ? null : n.get("unit").asString())));
                s = CompareScorer.score(truth, guesses, ings);
            }
            return new ReceiptDtos.CompareResult(job.getId(), modelNames.get(job.getModelId()), job.getStatus(),
                    job.getLatencyMs(), job.getOutputValid(), job.getError(),
                    s == null ? null : s.found(), s == null ? null : s.ingredientCorrect(),
                    s == null ? null : s.qtyCorrect(), s == null ? null : s.fullyCorrect(),
                    s == null ? null : s.accuracy(), job.getCreatedAt());
        }).toList();
        return new ReceiptDtos.CompareResponse(receipt.getId(), truth.size(), baseline, results);
    }

    /** 확정 전에 고쳐야 할 것. 뺀 줄은 보지 않는다. */
    static List<String> problems(ReceiptLine l, Ingredient ing, LocalDate purchasedAt) {
        if (l.isExcluded()) return List.of();
        List<String> p = new ArrayList<>();
        if (l.getIngredientId() == null) p.add("NO_INGREDIENT");
        if (l.getQty() == null) p.add("NO_QTY");
        Unit unit = parseUnit(l.getUnit());
        if (unit == null) p.add("NO_UNIT");
        else if (ing != null && unit.type() != ing.getUnitType()) p.add("UNIT_MISMATCH");
        if (l.getExpiresAt() != null && l.getExpiresAt().isBefore(purchasedAt)) p.add("INVALID_EXPIRY");
        return p;
    }

    private ReceiptResponse toResponse(Receipt r) {
        List<ReceiptLine> lines = r.getLines();
        Set<Long> ids = new HashSet<>();
        lines.forEach(l -> {
            if (l.getIngredientId() != null) ids.add(l.getIngredientId());
            if (l.getAiIngredientId() != null) ids.add(l.getAiIngredientId());
        });
        Map<Long, Ingredient> ings = ingredients.getAll(ids);
        LocalDate purchasedAt = purchasedAt(r);
        List<LineResponse> lineResponses = lines.stream().map(l -> {
            Ingredient ing = ings.get(l.getIngredientId());
            Suggestion suggestion = l.isUserAdded() ? null : new Suggestion(
                    Boolean.TRUE.equals(l.getAiIsIngredient()), l.getAiName(), l.getAiIngredientId(),
                    nameOf(ings.get(l.getAiIngredientId())), l.getAiQty(), l.getAiUnit(), l.getAiExpiresAt());
            return new LineResponse(l.getId(), l.getLineNo(), l.getRawName(), l.getRawQty(), l.getRawPrice(),
                    l.isUserAdded(), suggestion, l.getIngredientId(), nameOf(ing), l.getQty(), l.getUnit(),
                    l.getExpiresAt(), l.isExcluded(), problems(l, ing, purchasedAt));
        }).toList();
        boolean canConfirm = r.getStatus() == Receipt.Status.PARSED
                && lineResponses.stream().allMatch(l -> l.problems().isEmpty())
                && lineResponses.stream().anyMatch(l -> !l.excluded());

        String model = r.getModelId() == null ? null
                : models.findById(r.getModelId()).map(AiModel::getName).orElse(null);
        AiJob job = r.getLastJobId() == null ? null : jobs.findById(r.getLastJobId()).orElse(null);
        return new ReceiptResponse(r.getId(), r.getStatus(), r.getStoreName(), r.getPurchasedAt(),
                r.getTotalAmount(), model, r.getParseMs(), r.getLastJobId(), job == null ? null : job.getStatus(),
                job == null ? null : job.getError(), r.getCreatedAt(), r.getConfirmedAt(), canConfirm, lineResponses);
    }

    private void requireImage(Receipt receipt) {
        if (!images.exists(receipt.getImagePath())) {
            throw ApiException.conflict("RECEIPT_IMAGE_MISSING", ReceiptImageStore.MISSING_MESSAGE);
        }
    }

    private Receipt find(Long householdId, Long receiptId) {
        return receipts.findByIdAndHouseholdId(receiptId, householdId)
                .orElseThrow(() -> ApiException.notFound("RECEIPT_NOT_FOUND", "영수증을 찾을 수 없어요"));
    }

    private static ReceiptLine findLine(Receipt receipt, Long lineId) {
        return receipt.getLines().stream().filter(l -> l.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("LINE_NOT_FOUND", "품목을 찾을 수 없어요"));
    }

    private LocalDate purchasedAt(Receipt r) {
        return r.getPurchasedAt() != null ? r.getPurchasedAt() : LocalDate.ofInstant(r.getCreatedAt(), clock.getZone());
    }

    private LocalDate defaultExpiry(Receipt r, Ingredient ing) {
        return ing.getDefaultShelfLifeDays() == null ? null : purchasedAt(r).plusDays(ing.getDefaultShelfLifeDays());
    }

    private static Unit parseUnit(String unit) {
        if (unit == null) return null;
        try {
            return Unit.from(unit);
        } catch (ApiException e) {
            return null;
        }
    }

    private static String nameOf(Ingredient ing) {
        return ing == null ? null : ing.getCanonicalName();
    }
}
