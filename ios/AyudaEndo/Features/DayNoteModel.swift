import Foundation
import Observation

/// The note sheet shared by "Hoy" and "Calendario" (S4), mirroring Android `DayNoteViewModel`. The sheet is closed
/// while [date] is nil. Saving applies the shared day note rules: trimmed, at most 500 characters, an empty note
/// deletes the day's note. On success or delete the sheet closes; a note that is too long or a failed write keeps it
/// open with the draft. The text is user content: it is never logged.
@MainActor
@Observable
final class DayNoteModel {
    private(set) var date: LocalDate?
    private(set) var loading = false
    /// The day already has a stored note, so "Borrar nota" is offered.
    private(set) var hasSaved = false
    private(set) var draft = ""
    /// The last save or delete failed; the draft is kept.
    private(set) var failed = false

    @ObservationIgnored private let notes: any DayNoteRepository
    @ObservationIgnored private var loadTask: Task<Void, Never>?

    init(notes: any DayNoteRepository) {
        self.notes = notes
    }

    var isOpen: Bool { date != nil }

    /// The characters the 500 limit counts: the trimmed draft, in code points.
    var length: Int { SharedRules.dayNoteLength(SharedRules.dayNoteNormalized(draft)) }

    var tooLong: Bool { length > SharedRules.dayNoteMaxLength }

    /// Opens the sheet for [day] and loads its note, if any.
    func open(_ day: LocalDate) async {
        loadTask?.cancel()
        date = day
        loading = true
        hasSaved = false
        draft = ""
        failed = false
        let task = Task { [notes] in
            // A note that cannot be read is shown as an empty day: the gate reports storage failures.
            let saved: String? = try? await notes.get(date: day)
            guard !Task.isCancelled, self.date == day else { return }
            self.hasSaved = saved != nil
            self.draft = saved ?? ""
            self.loading = false
        }
        loadTask = task
        await task.value
    }

    func setDraft(_ text: String) {
        draft = text
        failed = false
    }

    func save() async {
        guard let day = date, !loading else { return }
        let decision = SharedRules.decideDayNote(draft)
        do {
            switch decision.action {
            case .save: try await notes.save(date: day, text: decision.text)
            case .delete: try await notes.delete(date: day)
            case .tooLong: return
            }
            close()
        } catch is CancellationError {
            return
        } catch {
            failed = true
        }
    }

    func delete() async {
        guard let day = date else { return }
        do {
            try await notes.delete(date: day)
            close()
        } catch is CancellationError {
            return
        } catch {
            failed = true
        }
    }

    func close() {
        loadTask?.cancel()
        loadTask = nil
        date = nil
        loading = false
        hasSaved = false
        draft = ""
        failed = false
    }
}
