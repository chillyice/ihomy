import SwiftUI

struct ItemFinderResults: View {
    @Environment(AppEnvironment.self) private var env
    @Bindable var store: ItemStore
    let initialSearch: Bool
    let close: () -> Void
    let open: (ItemRow) -> Void
    let register: () -> Void

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let hits = store.filteredHits
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                Text(store.searchBusy ? "正在查找" : "找到 \(hits.count) 件")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(palette.text)
                if !store.searchResults.isEmpty {
                    Text(store.searchSource == "ai" ? "语义查找" : "关键词")
                        .font(.caption).foregroundStyle(palette.textSecondary)
                }
                Spacer(minLength: 4)
                Button(action: close) {
                    Image(systemName: "xmark")
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }
            .padding(.leading, 14)
            Divider()
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    if store.searchBusy {
                        HStack(spacing: 10) {
                            ProgressView().tint(palette.brand)
                            Text(store.aiSearching ? "正在尝试语义查找…" : "正在查找…")
                            if store.aiSearching {
                                Button("停止") { store.stopSearch() }
                                    .frame(minHeight: 44)
                            }
                        }.padding(14)
                    } else if store.searchError {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(store.searchSource == "keyword" ? "没有直接匹配，语义查找暂不可用。" : "暂时无法查找，请重试。")
                                .foregroundStyle(palette.textSecondary)
                            Button("重试") { Task { await store.search(activate: !initialSearch) } }
                                .frame(minHeight: 44)
                        }.padding(14)
                    } else {
                        if !store.searchResults.isEmpty {
                            ItemResultFilter(store: store).padding(.horizontal, 10)
                        }
                        if hits.isEmpty {
                            Text(store.searchResults.isEmpty ? "未找到相关物品，可以换个说法或登记放置位置。" : "这里没有匹配的物品，请调整筛选范围。")
                                .foregroundStyle(palette.textSecondary).padding(14)
                        }
                        ForEach(hits) { row in
                            result(row)
                            Divider()
                        }
                        Button("登记物品位置", action: register)
                            .padding(.horizontal, 14)
                            .frame(minHeight: 48)
                    }
                }
                .scrollTargetLayout()
            }
            .scrollDismissesKeyboard(.interactively)
            .scrollPosition(id: $store.resultAnchor, anchor: .top)
        }
        .font(.subheadline)
        .tint(palette.brand)
        .frame(
            maxWidth: env.layout.isMobileLayout ? .infinity : 368,
            maxHeight: initialSearch ? .infinity : 440, alignment: .top
        )
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(palette.border, lineWidth: 1))
        .shadow(color: Color.black.opacity(palette.isWarm ? 0.1 : 0.18), radius: 16, y: 7)
    }

    private func result(_ row: ItemRow) -> some View {
        let active = row.id == store.focusedItemId
        return Button {
            open(row)
        } label: {
            HStack(alignment: .top, spacing: 12) {
                Group {
                    if let image = row.imageUrl, !image.isEmpty {
                        RemoteImage(path: image)
                    } else {
                        Image(systemName: "shippingbox").foregroundStyle(palette.textSecondary)
                    }
                }
                .frame(width: 40, height: 40)
                .background(palette.backgroundSecondary)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                VStack(alignment: .leading, spacing: 5) {
                    Text(row.displayName).font(.body.weight(.medium)).foregroundStyle(palette.text)
                    if let position = row.position, !position.isEmpty {
                        Text(position).font(.subheadline).foregroundStyle(palette.text)
                    }
                    Text(row.locationText).font(.footnote).foregroundStyle(palette.textSecondary)
                    Text((active ? "已选 · " : "") + row.precision + " · " + (row.canLocate ? "在图中查看" : "查看记录"))
                        .font(.footnote.weight(.medium)).foregroundStyle(palette.brand)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .fixedSize(horizontal: false, vertical: true)
            }
            .multilineTextAlignment(.leading)
            .padding(14)
            .background(palette.brand.opacity(active ? 0.09 : 0))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

struct ItemReadRecord: View {
    @Environment(\.dismiss) private var dismiss
    let store: ItemStore
    let row: ItemRow
    @State private var editing = false

    var body: some View {
        if editing {
            ItemFormSheet(store: store, existing: row)
        } else {
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        Text(row.displayName).font(.title3.bold())
                        if let position = row.position, !position.isEmpty {
                            Text(position).font(.body.weight(.medium))
                        }
                        Text(row.locationText).foregroundStyle(.secondary)
                        if let note = row.note, !note.isEmpty { Text(note) }
                        if store.canModify(row) {
                            Button("补充位置") { editing = true }
                                .buttonStyle(.borderedProminent)
                        } else {
                            Label("此记录只读", systemImage: "lock")
                                .font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(20)
                }
                .navigationTitle("物品记录")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("关闭") { dismiss() } }
                }
            }
        }
    }
}
