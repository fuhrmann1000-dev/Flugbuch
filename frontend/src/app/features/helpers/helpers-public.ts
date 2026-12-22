import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '@ngx-translate/core';
import { HelperService } from '../../core/services/helper';
import { HelperPublicDto, shortDate, weekdayKey } from '../../core/models/helper.model';
import { LanguageSwitcherComponent } from '../../core/layout/language-switcher/language-switcher';

/**
 * Public, reduced listing of confirmed helpers (tickets #54, #66): no login
 * required. First name, skills and days per event - never contact details.
 */
@Component({
    selector: 'app-helpers-public',
    standalone: true,
    imports: [CommonModule, RouterLink, TranslatePipe, LanguageSwitcherComponent],
    templateUrl: './helpers-public.html',
    styleUrls: ['./helpers.scss'],
})
export class HelpersPublicComponent implements OnInit {
    public readonly helpers = signal<HelperPublicDto[]>([]);
    public readonly isLoading = signal(true);
    public readonly hasError = signal(false);

    public readonly weekdayKey = weekdayKey;
    public readonly shortDate = shortDate;

    private readonly helperService = inject(HelperService);

    public ngOnInit(): void {
        this.helperService.getPublicList().subscribe({
            next: helpers => {
                this.helpers.set(helpers);
                this.isLoading.set(false);
            },
            error: () => {
                this.hasError.set(true);
                this.isLoading.set(false);
            }
        });
    }
}
