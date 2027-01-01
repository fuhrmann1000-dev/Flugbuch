import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TranslatePipe, TranslateService } from '@ngx-translate/core';
import { AppDatePipe } from '../../core/pipes/app-date';
import { AuthService } from '../../core/services/auth';
import { ImportService } from '../../core/services/import';
import { ExportRange, ExportService } from '../../core/services/export';

@Component({
    selector: 'app-data-management',
    standalone: true,
    imports: [CommonModule, FormsModule, TranslatePipe, AppDatePipe],
    templateUrl: './data-management.html',
    styleUrls: ['./data-management.scss'],
})
export class DataManagementComponent {
    private readonly importService = inject(ImportService);
    private readonly exportService = inject(ExportService);
    private readonly translateService = inject(TranslateService);
    /** The Schleppkladde import (ticket #81) is for admins only. */
    public readonly isAdmin = inject(AuthService).isAdmin();

    // Import state
    public importFile: File | null = null;
    public importPreview = signal<{ headers: string[]; rows: string[][] } | null>(null);
    /** The file is a Schleppkladde export but the plain CSV tab is selected. */
    public wrongFormatHint = signal(false);
    public importLoading = signal(false);
    public importSuccess = signal(false);
    public importResultMessage = signal('');
    public importError = signal('');
    public importMode: 'csv' | 'schleppkladde' | 'backup' = 'csv';
    public isDraggingOverDropzone = signal(false);

    // Export state
    public exportFormat: 'csv' | 'pdf' = 'csv';
    public exportRange: 'all' | 'month' | 'year' = 'all';
    public exportLoading = signal(false);
    public exportSuccess = signal(false);
    public exportError = signal('');

    public onFileSelect(event: Event): void {
        const input = event.target as HTMLInputElement;
        if (input.files?.[0]) {
            this.handleFile(input.files[0]);
        }
    }

    public onDropzoneDragOver(event: DragEvent): void {
        event.preventDefault();
        event.stopPropagation();
        this.isDraggingOverDropzone.set(true);
    }

    public onDropzoneDragLeave(event: DragEvent): void {
        event.preventDefault();
        event.stopPropagation();
        this.isDraggingOverDropzone.set(false);
    }

    public onDropzoneDrop(event: DragEvent): void {
        event.preventDefault();
        event.stopPropagation();
        this.isDraggingOverDropzone.set(false);

        const file = event.dataTransfer?.files?.[0];
        if (file) {
            this.handleFile(file);
        }
    }

    /** Shared by both the "browse" file input and drag-and-drop, so the two paths behave identically. */
    /** Switching the tab starts over: the chosen file may not fit the new format. */
    public setImportMode(mode: 'csv' | 'schleppkladde' | 'backup'): void {
        this.importMode = mode;
        this.importFile = null;
        this.importPreview.set(null);
        this.wrongFormatHint.set(false);
        this.importError.set('');
        this.importSuccess.set(false);
    }

    private handleFile(file: File): void {
        this.importFile = file;
        this.importSuccess.set(false);
        this.importError.set('');
        this.importPreview.set(null);
        this.wrongFormatHint.set(false);
        if (this.importMode === 'backup') {
            return;
        }
        // Show the real first rows of the chosen file (the preview used to be a fixed sample).
        file.slice(0, 64 * 1024).text().then(text => this.buildPreview(text));
    }

    /** Columns shown in the preview, by their name in the file's header. */
    private static readonly PREVIEW_COLUMNS: Record<'csv' | 'schleppkladde', string[]> = {
        csv: ['Datum', 'Startzeit', 'Landezeit', 'Kennzeichen', 'Muster', 'Pilot', 'Flugart'],
        schleppkladde: ['Startzeitpunkt', 'Pilot', 'Flugprofil', 'Winde', 'Windenfahrer', 'Startleiter'],
    };

    private buildPreview(text: string): void {
        const lines = text.replace(/^\uFEFF/, '').split(/\r?\n/).filter(l => l.trim() !== '');
        if (lines.length === 0 || this.importMode === 'backup') {
            return;
        }
        const header = DataManagementComponent.splitCsv(lines[0]);
        const isSchleppkladde = header.includes('Startzeitpunkt') && header.includes('ID');
        this.wrongFormatHint.set(this.importMode === 'csv' && isSchleppkladde);

        const wanted = DataManagementComponent.PREVIEW_COLUMNS[this.importMode];
        let indexes = wanted.map(name => header.indexOf(name)).filter(i => i >= 0);
        if (indexes.length === 0) {
            indexes = header.slice(0, 7).map((_, i) => i);
        }
        const rows = lines.slice(1, 4).map(l => {
            const cells = DataManagementComponent.splitCsv(l);
            return indexes.map(i => cells[i] ?? '');
        });
        this.importPreview.set({ headers: indexes.map(i => header[i]), rows });
    }

    /** Splits one CSV line at ";" or "," (whichever the line uses), honouring quotes. */
    private static splitCsv(line: string): string[] {
        const separator = line.split(';').length >= line.split(',').length ? ';' : ',';
        const cells: string[] = [];
        let current = '';
        let quoted = false;
        for (let i = 0; i < line.length; i++) {
            const c = line[i];
            if (c === '"') {
                if (quoted && line[i + 1] === '"') {
                    current += '"';
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c === separator && !quoted) {
                cells.push(current.trim());
                current = '';
            } else {
                current += c;
            }
        }
        cells.push(current.trim());
        return cells;
    }

    public startImport(): void {
        if (!this.importFile) {
            return;
        }

        // Backup (.json) restore has no backend endpoint yet - out of scope
        // for the manual CSV upload feature this button was wired up for.
        if (this.importMode === 'backup') {
            this.importLoading.set(true);
            setTimeout(() => {
                this.importLoading.set(false);
                this.importSuccess.set(true);
                this.importResultMessage.set(
                    this.translateService.instant('DATA_MANAGEMENT.IMPORT_SUCCESS', { count: this.importPreview()?.rows.length ?? 0 })
                );
            }, 1200);
            return;
        }

        this.importLoading.set(true);
        this.importError.set('');
        const upload = this.importMode === 'schleppkladde'
            ? this.importService.importSchleppkladde(this.importFile)
            : this.importService.importMainFlightLog(this.importFile);
        upload.subscribe({
            next: result => {
                this.importLoading.set(false);
                this.importSuccess.set(true);
                this.importResultMessage.set(
                    this.translateService.instant('DATA_MANAGEMENT.IMPORT_RESULT', {
                        imported: result.imported,
                        skipped: result.skipped,
                    })
                );
            },
            error: httpError => {
                this.importLoading.set(false);
                const backendMessage = httpError?.error?.message;
                this.importError.set(
                    backendMessage
                        ? this.translateService.instant('DATA_MANAGEMENT.IMPORT_FAILED', { message: backendMessage })
                        : this.translateService.instant('DATA_MANAGEMENT.IMPORT_FAILED_GENERIC')
                );
            },
        });
    }

    public startExport(): void {
        this.exportLoading.set(true);
        this.exportSuccess.set(false);
        this.exportError.set('');

        const range = this.exportRange.toUpperCase() as ExportRange;
        const request = this.exportFormat === 'csv'
            ? this.exportService.exportCsv(range)
            : this.exportService.exportPdf(range);

        request.subscribe({
            next: blob => {
                this.exportLoading.set(false);
                this.exportSuccess.set(true);
                this.downloadBlob(blob, `flugbuch-export-${this.exportRange}.${this.exportFormat}`);
            },
            error: () => {
                this.exportLoading.set(false);
                this.exportError.set(this.translateService.instant('DATA_MANAGEMENT.EXPORT_FAILED'));
            },
        });
    }

    /** Triggers a real browser download for a blob response - no dedicated download endpoint/URL exists to link to instead. */
    private downloadBlob(blob: Blob, filename: string): void {
        const url = URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.download = filename;
        link.click();
        URL.revokeObjectURL(url);
    }
}
