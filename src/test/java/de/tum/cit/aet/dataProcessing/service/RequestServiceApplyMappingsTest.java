package de.tum.cit.aet.dataProcessing.service;

import de.tum.cit.aet.ai.dto.AnalyzedChunkDTO;
import de.tum.cit.aet.ai.dto.FairnessReportDTO;
import de.tum.cit.aet.ai.dto.LlmTokenTotalsDTO;
import de.tum.cit.aet.ai.service.ContributionFairnessService;
import de.tum.cit.aet.ai.dto.FairnessReportWithUsageDTO;
import de.tum.cit.aet.analysis.domain.AnalyzedChunk;
import de.tum.cit.aet.analysis.domain.ExerciseEmailMapping;
import de.tum.cit.aet.analysis.repository.AnalyzedChunkRepository;
import de.tum.cit.aet.analysis.repository.ExerciseEmailMappingRepository;
import de.tum.cit.aet.analysis.repository.ExerciseTemplateAuthorRepository;
import de.tum.cit.aet.analysis.service.AnalysisQueryService;
import de.tum.cit.aet.analysis.service.AnalysisResultPersistenceService;
import de.tum.cit.aet.analysis.service.GitContributionAnalysisService;
import de.tum.cit.aet.analysis.service.cqi.CqiRecalculationService;
import de.tum.cit.aet.analysis.dto.RepositoryAnalysisResultDTO;
import de.tum.cit.aet.repositoryProcessing.domain.Student;
import de.tum.cit.aet.repositoryProcessing.domain.TeamParticipation;
import de.tum.cit.aet.repositoryProcessing.dto.*;
import de.tum.cit.aet.repositoryProcessing.repository.StudentRepository;
import de.tum.cit.aet.repositoryProcessing.repository.TeamParticipationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * Tests for email-mapping application logic in {@link AnalysisResultPersistenceService}.
 */
@ExtendWith(MockitoExtension.class)
class RequestServiceApplyMappingsTest {

    @Mock private AnalyzedChunkRepository analyzedChunkRepository;
    @Mock private ExerciseEmailMappingRepository emailMappingRepository;
    @Mock private TeamParticipationRepository teamParticipationRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private ContributionFairnessService fairnessService;
    @Mock private ExerciseTemplateAuthorRepository templateAuthorRepository;
    @Mock private GitContributionAnalysisService gitContributionAnalysisService;
    @Mock private CqiRecalculationService cqiRecalculationService;
    @Mock private ExerciseTeamLifecycleService cleanupService;
    @Mock private AnalysisQueryService queryService;
    @Mock private TransactionTemplate transactionTemplate;

    @Captor private ArgumentCaptor<List<AnalyzedChunk>> chunksCaptor;

    private AnalysisResultPersistenceService service;

    @BeforeEach
    void setUp() {
        service = new AnalysisResultPersistenceService(
                null, fairnessService, null,
                gitContributionAnalysisService, null, null, null,
                cqiRecalculationService, null,
                null, teamParticipationRepository, studentRepository,
                analyzedChunkRepository, templateAuthorRepository, emailMappingRepository,
                cleanupService, queryService, transactionTemplate);
    }

    // ── Unit tests for applyExistingEmailMappings ──────────────────────────

    @Test
    void applyMappings_matchingExternalChunk_becomesNonExternalAndUpdatesStudentStats() {
        TeamParticipation participation = new TeamParticipation();
        participation.setName("Team A");

        ExerciseEmailMapping mapping = new ExerciseEmailMapping(42L, "orphan@gmail.com", 1L, "Alice");
        when(emailMappingRepository.findAllByExerciseId(42L)).thenReturn(List.of(mapping));

        AnalyzedChunk externalChunk = new AnalyzedChunk();
        externalChunk.setAuthorEmail("orphan@gmail.com");
        externalChunk.setAuthorName("Unknown");
        externalChunk.setIsExternalContributor(true);
        externalChunk.setCommitShas("abc123,def456");
        externalChunk.setLinesChanged(200);

        AnalyzedChunk normalChunk = new AnalyzedChunk();
        normalChunk.setAuthorEmail("student@uni.de");
        normalChunk.setAuthorName("Bob");
        normalChunk.setIsExternalContributor(false);

        when(analyzedChunkRepository.findByParticipation(participation))
                .thenReturn(List.of(externalChunk, normalChunk));

        // Student "Alice" exists with some initial stats
        Student alice = new Student(1L, "alice", "Alice", "alice@uni.de", participation, 10, 300, 100, 400);
        when(studentRepository.findAllByTeam(participation)).thenReturn(List.of(alice));

        service.applyExistingEmailMappings(participation, 42L);

        verify(analyzedChunkRepository).saveAll(any());
        assertFalse(externalChunk.getIsExternalContributor());
        assertEquals("Alice", externalChunk.getAuthorName());
        // Normal chunk must be untouched
        assertFalse(normalChunk.getIsExternalContributor());
        assertEquals("Bob", normalChunk.getAuthorName());

        // Student stats should include the remapped chunk's contributions
        verify(studentRepository).save(alice);
        assertEquals(12, alice.getCommitCount(), "2 commits from chunk should be added");
        assertEquals(600, alice.getLinesChanged(), "200 lines from chunk should be added");
        // linesAdded/linesDeleted split proportionally: 300/(300+100) = 75% added
        assertEquals(450, alice.getLinesAdded(), "linesAdded should increase proportionally");
        assertEquals(150, alice.getLinesDeleted(), "linesDeleted should increase proportionally");

        // CQI should be recalculated after remapping
        verify(cqiRecalculationService).recalculateFromChunks(
                eq(participation), eq(List.of(externalChunk, normalChunk)));
    }

    @Test
    void applyMappings_emailMatchIsCaseInsensitive() {
        TeamParticipation participation = new TeamParticipation();
        participation.setName("Team B");

        ExerciseEmailMapping mapping = new ExerciseEmailMapping(42L, "Orphan@Gmail.COM", 1L, "Alice");
        when(emailMappingRepository.findAllByExerciseId(42L)).thenReturn(List.of(mapping));

        AnalyzedChunk chunk = new AnalyzedChunk();
        chunk.setAuthorEmail("orphan@gmail.com");
        chunk.setIsExternalContributor(true);

        when(analyzedChunkRepository.findByParticipation(participation))
                .thenReturn(List.of(chunk));
        when(studentRepository.findAllByTeam(participation)).thenReturn(List.of());

        service.applyExistingEmailMappings(participation, 42L);

        assertFalse(chunk.getIsExternalContributor());
        assertEquals("Alice", chunk.getAuthorName());

        // CQI should be recalculated after remapping
        verify(cqiRecalculationService).recalculateFromChunks(eq(participation), eq(List.of(chunk)));
    }

    @Test
    void applyMappings_nonExternalChunkWithMatchingEmail_isNotOverwritten() {
        TeamParticipation participation = new TeamParticipation();
        participation.setName("Team C");

        ExerciseEmailMapping mapping = new ExerciseEmailMapping(42L, "student@uni.de", 1L, "Alice");
        when(emailMappingRepository.findAllByExerciseId(42L)).thenReturn(List.of(mapping));

        AnalyzedChunk chunk = new AnalyzedChunk();
        chunk.setAuthorEmail("student@uni.de");
        chunk.setAuthorName("Bob");
        chunk.setIsExternalContributor(false);

        when(analyzedChunkRepository.findByParticipation(participation))
                .thenReturn(List.of(chunk));

        service.applyExistingEmailMappings(participation, 42L);

        verify(analyzedChunkRepository, never()).saveAll(any());
        assertEquals("Bob", chunk.getAuthorName());

        // CQI should NOT be recalculated when no chunks were remapped
        verify(cqiRecalculationService, never()).recalculateFromChunks(any(), any());
    }

    // ── Integration test: saveAIAnalysisResultWithUsage calls applyExistingEmailMappings ──

    @Test
    @SuppressWarnings("unchecked")
    void saveAIAnalysisResultWithUsage_withExistingMapping_appliesMappingToSavedChunks() {
        // Make transactionTemplate.executeWithoutResult actually run the callback
        doAnswer(inv -> {
            inv.getArgument(0, Consumer.class).accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        Long exerciseId = 42L;

        // Build a minimal TeamRepositoryDTO
        TeamDTO teamDTO = new TeamDTO(1L, "Team Alpha", "alpha",
                List.of(new ParticipantDTO(100L, "alice", "Alice", "alice@uni.de")),
                null);
        ParticipationDTO participationDTO = new ParticipationDTO(teamDTO, 10L, "https://repo", 5);
        TeamRepositoryDTO repo = new TeamRepositoryDTO(participationDTO, List.of(), "/tmp/repo", true, null);

        // TeamParticipation must exist in DB
        TeamParticipation teamParticipation = new TeamParticipation();
        teamParticipation.setName("Team Alpha");
        teamParticipation.setExerciseId(exerciseId);
        when(teamParticipationRepository.findByParticipation(10L))
                .thenReturn(Optional.of(teamParticipation));
        when(teamParticipationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Students
        Student student = new Student(100L, "alice", "Alice", "alice@uni.de", teamParticipation, 20, 500, 50, 550);
        when(studentRepository.findAllByTeam(teamParticipation)).thenReturn(List.of(student));

        // No template author
        when(templateAuthorRepository.findByExerciseId(exerciseId)).thenReturn(List.of());

        // Orphan detection returns no orphans
        when(gitContributionAnalysisService.analyzeRepositoryWithOrphans(eq(repo), eq(Set.of())))
                .thenReturn(new RepositoryAnalysisResultDTO(Map.of(), List.of()));

        // Fairness service returns one external chunk
        AnalyzedChunkDTO externalChunkDTO = new AnalyzedChunkDTO(
                "chunk-1", "orphan@gmail.com", "Unknown", "feature",
                5.0, 3.0, 4.0, 0.9, "Some reasoning",
                List.of("abc123"), List.of("add feature"), LocalDateTime.now(),
                100, false, 0, 1, false, null, true, null);

        FairnessReportDTO fairnessReport = new FairnessReportDTO(
                "Team Alpha", 75.0, Map.of(), Map.of(),
                false, List.of(), null,
                List.of(externalChunkDTO), null);
        when(fairnessService.analyzeFairnessWithUsage(eq(repo), eq(Set.of()), isNull()))
                .thenReturn(new FairnessReportWithUsageDTO(fairnessReport, LlmTokenTotalsDTO.empty()));

        // saveAll for chunks: capture and return the same list
        when(analyzedChunkRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

        // An existing email mapping was created before clear+re-run
        ExerciseEmailMapping mapping = new ExerciseEmailMapping(exerciseId, "orphan@gmail.com", 100L, "Alice");
        when(emailMappingRepository.findAllByExerciseId(exerciseId)).thenReturn(List.of(mapping));

        // findByParticipation returns the chunks that were just saved
        // (simulates DB round-trip)
        when(analyzedChunkRepository.findByParticipation(teamParticipation)).thenAnswer(inv -> {
            AnalyzedChunk chunk = new AnalyzedChunk();
            chunk.setAuthorEmail("orphan@gmail.com");
            chunk.setAuthorName("Unknown");
            chunk.setIsExternalContributor(true);
            chunk.setCommitShas("abc123");
            chunk.setLinesChanged(100);
            return List.of(chunk);
        });

        // Act
        service.saveAIAnalysisResultWithUsage(repo, exerciseId);

        // Assert: saveAll was called twice — once for saveAnalyzedChunks,
        // once for applyExistingEmailMappings
        verify(analyzedChunkRepository, times(2)).saveAll(chunksCaptor.capture());

        // The second saveAll should contain the updated chunk
        List<AnalyzedChunk> appliedChunks = chunksCaptor.getAllValues().get(1);
        assertEquals(1, appliedChunks.size());
        AnalyzedChunk applied = appliedChunks.get(0);
        assertFalse(applied.getIsExternalContributor(),
                "Chunk should no longer be marked as external after mapping is applied");
        assertEquals("Alice", applied.getAuthorName(),
                "Chunk author name should be updated to the mapped student name");

        // Student stats should be updated with the remapped chunk
        verify(studentRepository).save(student);
        assertEquals(21, student.getCommitCount(), "1 commit from mapped chunk should be added to original 20");
        assertEquals(650, student.getLinesChanged(), "100 lines from mapped chunk should be added to original 550");

        // CQI should be recalculated after remapping
        verify(cqiRecalculationService).recalculateFromChunks(eq(teamParticipation), any());
    }
}
