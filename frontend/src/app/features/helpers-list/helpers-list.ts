import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TranslatePipe, TranslateService } from '@ngx-translate/core';
import { HelperService } from '../../core/services/helper';
import { HelperEventService } from '../../core/services/helper-event';
import { AuthService } from '../../core/services/auth';
import {
    HelperAdminDto, HelperDayCoverage, HelperEvent, HelperPublicDto, fullDate, shortDate, weekdayKey,
} from '../../core/models/helper.model';

/**
 * In-app helper listing (tickets #54, #66) for every logged-in pilot.
 * Organizers and admins pick an event and get the per-day overview (how many
 * helpers, who, which skills), the full contact list, CSV export and delete.
 * Everyone else sees the same reduced view as the public listing.
 */
@Component({
    selector: 'app-helpers-list',
    standalone: true,
    imports: [CommonModule, FormsModule, RouterLink, TranslatePipe],
    templateUrl: './helpers-list.html',
    styleUrls: ['./helpers-list.scss'],
})
export class HelpersListComponent implements OnInit {
    public readonly isOrganizer = signal(false);
    public readonly events = signal<HelperEvent[]>([]);
    public selectedEventId: number | null = null;
    public readonly coverage = signal<HelperDayCoverage[]>([]);
    public readonly adminHelpers = signal<HelperAdminDto[]>([]);
    public readonly publicHelpers = signal<HelperPublicDto[]>([]);
    public readonly isLoading = signal(true);
    public readonly hasError = signal(false);
    public searchTerm = '';

    public readonly weekdayKey = weekdayKey;
    public readonly shortDate = shortDate;
    public readonly fullDate = fullDate;

    private readonly helperService = inject(HelperService);
    private readonly helperEventService = inject(HelperEventService);
    private readonly authService = inject(AuthService);
    private readonly translate = inject(TranslateService);

    public ngOnInit(): void {
        const organizer = this.authService.isOrganizer();
        this.isOrganizer.set(organizer);

        if (!organizer) {
            this.helperService.getPublicList().subscribe({
                next: helpers => {
                    this.publicHelpers.set(helpers);
                    this.isLoading.set(false);
                },
                error: () => this.fail()
            });
            return;
        }

        this.helperEventService.getAll().subscribe({
            next: events => {
                this.events.set(events);
                const preferred = events.find(e => e.status === 'OPEN') ?? events[0];
                this.selectedEventId = preferred?.id ?? null;
                this.loadSelected();
            },
            error: () => this.fail()
        });
    }

    public loadSelected(): void {
        this.isLoading.set(true);
        this.helperService.getAdminList(this.selectedEventId).subscribe({
            next: helpers => {
                this.adminHelpers.set(helpers);
                this.isLoading.set(false);
            },
            error: () => this.fail()
        });
        if (this.selectedEventId == null) {
            this.coverage.set([]);
            return;
        }
        this.helperEventService.coverage(this.selectedEventId).subscribe({
            next: coverage => this.coverage.set(coverage),
            error: () => this.coverage.set([])
        });
    }

    public exportCsv(): void {
        const event = this.events().find(e => e.id === this.selectedEventId);
        if (!event) {
            return;
        }
        this.helperEventService.exportCsv(event.id).subscribe(blob => {
            const url = URL.createObjectURL(blob);
            const link = document.createElement('a');
            link.href = url;
            link.download = `Helfer ${event.name}.csv`.replace(/[^\p{L}\p{N} ._-]/gu, '');
            link.click();
            URL.revokeObjectURL(url);
        });
    }

    public deleteHelper(helper: HelperAdminDto): void {
        const question = this.translate.instant('HELPERS.DELETE_CONFIRM', { name: `${helper.firstName} ${helper.lastName}` });
        if (!window.confirm(question)) {
            return;
        }
        this.helperService.delete(helper.id).subscribe({
            next: () => this.loadSelected(),
            error: () => this.hasError.set(true)
        });
    }

    public get filteredAdmin(): HelperAdminDto[] {
        const term = this.searchTerm.toLowerCase();
        if (!term) {
            return this.adminHelpers();
        }
        return this.adminHelpers().filter(h =>
            `${h.firstName} ${h.lastName}`.toLowerCase().includes(term) ||
            h.email.toLowerCase().includes(term) ||
            h.skills?.toLowerCase().includes(term)
        );
    }

    public get filteredPublic(): HelperPublicDto[] {
        const term = this.searchTerm.toLowerCase();
        if (!term) {
            return this.publicHelpers();
        }
        return this.publicHelpers().filter(h =>
            h.firstName.toLowerCase().includes(term) || h.skills?.toLowerCase().includes(term)
        );
    }

    private fail(): void {
        this.hasError.set(true);
        this.isLoading.set(false);
    }
}
