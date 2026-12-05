import SwiftUI

struct SearchDetailSheetView: View {
    @ObservedObject var viewModel: PhoneMapViewModel
    var isLandscape: Bool = false
    var onClose: () -> Void
    var onCategorySelected: (POICategory) -> Void
    var onCategoriesExpandedChanged: (Bool) -> Void = { _ in }

    @FocusState private var focusedField: PhoneMapViewModel.RouteFromToField?
    @State private var showAllCategories = false
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    private var isRegularWidth: Bool { horizontalSizeClass == .regular }
    private var contentMaxWidth: CGFloat { isRegularWidth ? 640 : .infinity }

    var body: some View {
        VStack(spacing: 0) {
            header
                .padding(.leading, 16)
                .padding(.trailing, 8)
                .padding(.top, 10)

            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    fieldSection
                        .padding(.horizontal, isLandscape ? 12 : 16)
                        .padding(.top, 8)

                    useCurrentLocationButton
                        .padding(.horizontal, isLandscape ? 12 : 16)
                        .padding(.leading, 2)
                        .padding(.top, 4)

                    if viewModel.isFromToSuggestionListVisible {
                        suggestionListSection
                            .padding(.top, 12)
                    } else {
                        categoriesSection
                            .padding(.top, 12)
                        historySection
                            .padding(.top, 8)
                    }
                    Color.clear.frame(height: 24)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
            }
        }
        .frame(maxWidth: contentMaxWidth, alignment: .top)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(AppColors.neutral50)
        .onChange(of: focusedField) { newValue in
            viewModel.isFromToFieldFocused = (newValue != nil)
            if let newValue { viewModel.onFromToFieldFocused(newValue) }
        }
        .onAppear {
            viewModel.beginSearchDetailFlow()
        }
        .onChange(of: viewModel.isSearchDetailFlowActive) { isActive in
            // Arka plana dokunarak kapatmada da klavye animasyonu sheet ile es zamanli baslasin.
            if !isActive { focusedField = nil }
        }
        .onDisappear {
            focusedField = nil
        }
        .onChange(of: showAllCategories) { newValue in
            onCategoriesExpandedChanged(newValue)
        }
    }

    private var suggestionListSection: some View {
        VStack(alignment: .leading, spacing: 0) {
            if viewModel.isFromToSearching && viewModel.fromToSuggestions.isEmpty {
                HStack {
                    ProgressView()
                        .scaleEffect(0.85)
                    Text("Aranıyor…")
                        .font(.system(size: 13))
                        .foregroundColor(AppColors.neutral500)
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 16)
            } else if viewModel.fromToSuggestions.isEmpty {
                Text("Sonuç bulunamadı")
                    .font(.system(size: 13))
                    .foregroundColor(AppColors.neutral500)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 16)
            } else {
                ForEach(viewModel.fromToSuggestions) { result in
                    suggestionRow(for: result)
                    Rectangle()
                        .fill(AppColors.neutral300.opacity(0.6))
                        .frame(height: 0.5)
                        .padding(.leading, 56)
                }
            }
        }
        .padding(.top, 4)
    }

    private func suggestionRow(for result: SearchResult) -> some View {
        Button {
            focusedField = nil
            viewModel.selectFromToSuggestion(result)
        } label: {
            HStack(alignment: .center, spacing: 12) {
                ZStack {
                    Circle()
                        .fill(iconColor(for: result).opacity(0.15))
                        .frame(width: 32, height: 32)
                    Image(systemName: iconName(for: result))
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(iconColor(for: result))
                }

                VStack(alignment: .leading, spacing: 2) {
                    Text(result.name)
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(AppColors.neutral900)
                        .lineLimit(1)
                    if let subtitle = result.address, !subtitle.isEmpty {
                        Text(subtitle)
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(AppColors.controlAccent)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func iconName(for result: SearchResult) -> String {
        switch (result.type ?? result.searchResultType ?? "").lowercased() {
        case "province", "district", "neighbor", "town", "suburb", "neighbourhood":
            return "building.2.fill"
        case "p", "poi", "brand":
            return "mappin.circle.fill"
        case "y", "street":
            return "road.lanes"
        default:
            return "location.circle.fill"
        }
    }

    private func iconColor(for result: SearchResult) -> Color {
        switch (result.type ?? result.searchResultType ?? "").lowercased() {
        case "province", "district", "neighbor", "town", "suburb", "neighbourhood":
            return AppColors.primary500
        case "p", "poi", "brand":
            return AppColors.green500
        case "y", "street":
            return AppColors.blue500
        default:
            return AppColors.neutral600
        }
    }

    private var categoriesSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Sık Kullanılanlar")
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(AppColors.neutral800)
                .padding(.leading, 4)
                .padding(.bottom, 8)

            LazyVGrid(
                columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 5),
                spacing: 12
            ) {
                ForEach(displayedCategories) { category in
                    categoryButton(for: category)
                }
                toggleCategoriesButton
            }
        }
    }

    private var displayedCategories: [POICategory] {
        showAllCategories ? POICategory.allCases : Array(POICategory.allCases.prefix(4))
    }

    private func categoryButton(for category: POICategory) -> some View {
        Button {
            focusedField = nil
            onCategorySelected(category)
        } label: {
            VStack(spacing: 4) {
                ZStack {
                    Circle()
                        .fill(Color(hex: category.iconColorHex))
                        .frame(width: 42, height: 42)
                    CategoryIconView(iconName: category.iconName, size: 18)
                        .foregroundColor(.white)
                }
                Text(category.displayName)
                    .font(.system(size: 10))
                    .foregroundColor(AppColors.neutral700)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }
        }
        .buttonStyle(.plain)
    }

    private var toggleCategoriesButton: some View {
        Button {
            withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) {
                showAllCategories.toggle()
            }
        } label: {
            VStack(spacing: 4) {
                ZStack {
                    Circle()
                        .fill(showAllCategories
                              ? AppColors.red600
                              : Color(red: 0x90/255, green: 0xCA/255, blue: 0xF9/255))
                        .frame(width: 42, height: 42)
                    Image(showAllCategories ? "close_two" : "ic_plus")
                        .renderingMode(.template)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 18, height: 18)
                        .foregroundColor(.white)
                }
                Text(showAllCategories ? "Daha Az" : "Daha Fazla")
                    .font(.system(size: 10, weight: .medium))
                    .foregroundColor(AppColors.neutral700)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private var historySection: some View {
        if !viewModel.searchHistory.isEmpty {
            VStack(alignment: .leading, spacing: 0) {
                Text("Geçmiş Aramalar")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(AppColors.neutral800)
                    .padding(.leading, 4)
                    .padding(.top, 5)
                    .padding(.bottom, 8)

                Rectangle()
                    .fill(AppColors.neutral500)
                    .frame(height: 1)

                ForEach(viewModel.searchHistory.prefix(3)) { item in
                    historyRow(for: item)
                }
            }
        }
    }

    private func historyRow(for result: SearchResult) -> some View {
        Button {
            focusedField = nil
            viewModel.selectHistoryItemAsDestination(result)
        } label: {
            HStack(spacing: 8) {
                Image("ic_last_search")
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .foregroundColor(AppColors.controlAccent)
                    .frame(width: 20, height: 20)

                Text(historyRowText(for: result))
                    .font(.system(size: 13))
                    .foregroundColor(AppColors.neutral900)
                    .lineLimit(1)

                Spacer(minLength: 0)
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 6)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func historyRowText(for result: SearchResult) -> String {
        var text = result.name
        if let subtitle = result.address, !subtitle.isEmpty {
            text = "\(result.name) • \(subtitle)"
        }
        return text
    }

    private var header: some View {
        HStack(alignment: .center) {
            Text("Arama Detayı")
                .font(.system(size: 20, weight: .bold))
                .foregroundColor(AppColors.neutral800)
            Spacer()
            Button {
                // Klavye, sheet'in cikis animasyonuyla ayni anda inmeli.
                focusedField = nil
                onClose()
            } label: {
                Image("ic_close")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 40, height: 40)
                    .frame(width: 55, height: 55)
            }
            .buttonStyle(.plain)
        }
    }

    private var fieldSection: some View {
        VStack(spacing: 12) {
            originFieldRow
            destinationFieldRow
        }
    }

    private var originFieldRow: some View {
        HStack(alignment: .center, spacing: 8) {
            VStack(spacing: 0) {
                Image("dot")
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 16, height: 16)
                    .foregroundColor(AppColors.neutral500)

                Path { path in
                    path.move(to: CGPoint(x: 0.5, y: 0))
                    path.addLine(to: CGPoint(x: 0.5, y: 24))
                }
                .stroke(Color.gray, style: StrokeStyle(lineWidth: 2, dash: [4, 4]))
                .frame(width: 1, height: 24)
            }
            .offset(y: 12)

            pillField(
                text: originBinding,
                placeholder: String(localized: "Nereden", bundle: LanguageChangeHelper.bundle),
                field: .origin,
                borderColor: AppColors.primary500,
                textColor: AppColors.neutral900
            ) {
                AnyView(
                    Button {
                        viewModel.clearFromToField(.origin)
                    } label: {
                        Image("ic_delete")
                            .renderingMode(.template)
                            .resizable()
                            .scaledToFit()
                            .frame(width: 16, height: 16)
                            .foregroundColor(.gray)
                    }
                    .buttonStyle(.plain)
                )
            }
        }
    }

    private var destinationFieldRow: some View {
        HStack(alignment: .center, spacing: 8) {
            Image("finish")
                .renderingMode(.template)
                .resizable()
                .scaledToFit()
                .frame(width: 20, height: 20)
                .foregroundColor(Color(red: 0, green: 0x7A/255, blue: 0xFF/255))

            pillField(
                text: destinationBinding,
                placeholder: String(localized: "Varış Noktası Seçin", bundle: LanguageChangeHelper.bundle),
                field: .destination,
                borderColor: Color(red: 0, green: 0xBC/255, blue: 0xD4/255),
                textColor: Color(red: 0, green: 0x7A/255, blue: 0xFF/255)
            ) {
                AnyView(
                    Button {
                        viewModel.swapFromToAddresses()
                    } label: {
                        Image("vector")
                            .renderingMode(.template)
                            .resizable()
                            .scaledToFit()
                            .frame(width: 25, height: 25)
                            .foregroundColor(Color(red: 0, green: 0x7A/255, blue: 0xFF/255))
                            .opacity(canSwap ? 1.0 : 0.4)
                    }
                    .buttonStyle(.plain)
                    .disabled(!canSwap)
                )
            }
        }
    }

    private var canSwap: Bool {
        !viewModel.searchTextOrigin.isEmpty || !viewModel.searchTextDestination.isEmpty
    }

    private var isOriginAlreadyCurrentLocation: Bool {
        viewModel.fromToStartAddress?.searchSource == "current_location"
    }

    private func pillField(
        text: Binding<String>,
        placeholder: String,
        field: PhoneMapViewModel.RouteFromToField,
        borderColor: Color,
        textColor: Color,
        @ViewBuilder trailing: () -> AnyView
    ) -> some View {
        HStack(spacing: 8) {
            TextField(placeholder, text: text)
                .textFieldStyle(.plain)
                .font(.system(size: 16))
                .foregroundColor(textColor)
                .focused($focusedField, equals: field)
                .autocorrectionDisabled(true)
                .submitLabel(.search)

            trailing()
                .frame(width: 22, height: 22)
        }
        .padding(.horizontal, 14)
        .frame(height: 50)
        .background(
            RoundedRectangle(cornerRadius: 25)
                .stroke(borderColor, lineWidth: 1)
                .background(
                    RoundedRectangle(cornerRadius: 25)
                        .fill(Color.clear)
                )
        )
    }

    private var useCurrentLocationButton: some View {
        HStack(spacing: 0) {
            Button {
                viewModel.useCurrentLocationAsOrigin()
            } label: {
                HStack(spacing: 4) {
                    Image("location")
                        .renderingMode(.template)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 18, height: 18)
                    Text("Konumum")
                        .font(.system(size: 13))
                }
                .foregroundColor(isOriginAlreadyCurrentLocation ? AppColors.neutral400 : AppColors.controlAccent)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
            }
            .buttonStyle(.plain)
            .disabled(isOriginAlreadyCurrentLocation)
            Spacer()
        }
    }

    private var originBinding: Binding<String> {
        Binding(
            get: { viewModel.searchTextOrigin },
            set: { viewModel.onFromToTextChanged($0, field: .origin) }
        )
    }

    private var destinationBinding: Binding<String> {
        Binding(
            get: { viewModel.searchTextDestination },
            set: { viewModel.onFromToTextChanged($0, field: .destination) }
        )
    }
}
